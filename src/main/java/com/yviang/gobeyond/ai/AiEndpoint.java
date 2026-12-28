package com.yviang.gobeyond.ai;

import com.openai.azure.AzureOpenAIServiceVersion;
import com.yviang.gobeyond.exception.BadRequestException;
import okhttp3.Dns;
import okhttp3.HttpUrl;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;

record AiEndpoint(String baseUrl, HttpUrl completionsUrl) {

    static final AzureOpenAIServiceVersion AZURE_LEGACY_VERSION = AzureOpenAIServiceVersion.getV2024_10_21();

    static AiEndpoint parse(String rawBaseUrl) {
        String normalized = DynamicChatClientFactory.normalizeBaseUrl(rawBaseUrl);
        URI uri;
        try {
            uri = URI.create(normalized);
        } catch (IllegalArgumentException ex) {
            throw invalidUrl();
        }
        boolean allowLocalMock = AiEndpointPolicy.allowsLocalMockEndpoints();
        boolean https = "https".equalsIgnoreCase(uri.getScheme());
        if ((!https && !(allowLocalMock && "http".equalsIgnoreCase(uri.getScheme())))
                || uri.getHost() == null
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || uri.getPort() == 0 || uri.getPort() > 65535 || uri.getRawAuthority().endsWith(":")) {
            throw invalidUrl();
        }

        HttpUrl url = HttpUrl.parse(normalized);
        if (url == null || (!uri.getRawPath().isEmpty() && !url.encodedPath().equals(uri.getRawPath()))) {
            throw invalidUrl();
        }
        // Plain HTTP stays limited to loopback mock endpoints even under an acceptance profile.
        if (!https && !isLoopbackHost(url.host())) {
            throw invalidUrl();
        }
        validateHost(url.host());

        String canonicalBaseUrl = url.toString();
        if (canonicalBaseUrl.endsWith("/")) {
            canonicalBaseUrl = canonicalBaseUrl.substring(0, canonicalBaseUrl.length() - 1);
        }
        HttpUrl completionsUrl = HttpUrl.get(canonicalBaseUrl + "/chat/completions");
        return new AiEndpoint(canonicalBaseUrl, completionsUrl);
    }

    boolean usesAzureLegacyRouting() {
        String host = completionsUrl.host();
        return completionsUrl.encodedPath().equals("/chat/completions")
                && (host.endsWith(".openai.azure.com") || host.endsWith(".cognitiveservices.azure.com"));
    }

    boolean isOfficialDeepSeekChat() {
        return completionsUrl.isHttps() && completionsUrl.port() == 443
                && completionsUrl.host().equals("api.deepseek.com")
                && (completionsUrl.encodedPath().equals("/chat/completions")
                    || completionsUrl.encodedPath().equals("/v1/chat/completions"));
    }

    HttpUrl requestUrl(String model) {
        if (!usesAzureLegacyRouting()) {
            return completionsUrl;
        }
        return completionsUrl.newBuilder().encodedPath("/openai/deployments").addPathSegment(model)
                .addPathSegments("chat/completions").addQueryParameter("api-version", AZURE_LEGACY_VERSION.value()).build();
    }

    private static void validateHost(String host) {
        if (host.contains(":") || host.matches("[0-9.]+")) {
            validateLiteral(host);
            return;
        }

        String name = host.toLowerCase(Locale.ROOT);
        if (name.endsWith(".")) {
            name = name.substring(0, name.length() - 1);
        }
        if (AiEndpointPolicy.allowsLocalMockEndpoints() && isLoopbackName(name)) {
            return;
        }
        if (!name.contains(".") || name.endsWith(".localhost") || name.endsWith(".local")
                || name.endsWith(".internal") || name.endsWith(".home.arpa") || name.equals("home.arpa")) {
            throw invalidUrl();
        }
    }

    private static void validateLiteral(String host) {
        try {
            if (host.contains(":")) {
                // HttpUrl has already parsed and canonicalized this IPv6 literal.
                if (!host.contains("%")) {
                    InetAddress address = InetAddress.getByName(host);
                    if (isPublicAddress(address) || isAllowedLoopback(address)) {
                        return;
                    }
                }
            } else if (host.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")) {
                byte[] bytes = new byte[4];
                String[] octets = host.split("\\.");
                for (int i = 0; i < bytes.length; i++) {
                    int octet = Integer.parseInt(octets[i]);
                    if (octet > 255 || !Integer.toString(octet).equals(octets[i])) {
                        throw invalidUrl();
                    }
                    bytes[i] = (byte) octet;
                }
                InetAddress address = InetAddress.getByAddress(bytes);
                if (isPublicAddress(address) || isAllowedLoopback(address)) {
                    return;
                }
            }
        } catch (UnknownHostException ignored) {
            // An invalid IP literal is rejected below.
        }
        throw invalidUrl();
    }

    /** 回环主机名（仅在专用验收 profile 下放行）。 */
    private static boolean isLoopbackName(String name) {
        return name.equals("localhost") || name.endsWith(".localhost");
    }

    /** 字面量主机是否为回环地址，且当前 profile 允许本地 mock 端点。 */
    private static boolean isLoopbackHost(String host) {
        if (host.contains(":") || host.matches("[0-9.]+")) {
            try {
                if (host.contains(":")) {
                    return !host.contains("%") && InetAddress.getByName(host).isLoopbackAddress();
                }
                if (host.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")) {
                    String[] octets = host.split("\\.");
                    byte[] bytes = new byte[4];
                    for (int i = 0; i < bytes.length; i++) {
                        int octet = Integer.parseInt(octets[i]);
                        if (octet > 255 || !Integer.toString(octet).equals(octets[i])) {
                            return false;
                        }
                        bytes[i] = (byte) octet;
                    }
                    return InetAddress.getByAddress(bytes).isLoopbackAddress();
                }
            } catch (UnknownHostException | NumberFormatException ignored) {
                return false;
            }
            return false;
        }
        String name = host.toLowerCase(Locale.ROOT);
        if (name.endsWith(".")) {
            name = name.substring(0, name.length() - 1);
        }
        return isLoopbackName(name);
    }

    private static boolean isAllowedLoopback(InetAddress address) {
        return AiEndpointPolicy.allowsLocalMockEndpoints() && address.isLoopbackAddress();
    }

    static List<InetAddress> resolvePublicAddresses(Dns resolver, String host) throws UnknownHostException {
        List<InetAddress> addresses = List.copyOf(resolver.lookup(host));
        if (addresses.isEmpty() || addresses.stream().anyMatch(address -> !isPublicAddress(address) && !isAllowedLoopback(address))) {
            throw new UnknownHostException("AI 服务域名必须解析到公网地址");
        }
        // OkHttp connects to this exact result while retaining the original TLS hostname.
        return addresses;
    }

    private static boolean isPublicAddress(InetAddress address) {
        byte[] bytes = address.getAddress();
        int first = bytes[0] & 0xff;
        int second = bytes[1] & 0xff;
        int third = bytes[2] & 0xff;
        if (bytes.length == 4) {
            return first > 0 && first < 224 && first != 10 && first != 127
                    && !(first == 100 && second >= 64 && second <= 127)
                    && !(first == 169 && second == 254)
                    && !(first == 172 && second >= 16 && second <= 31)
                    && !(first == 192 && (second == 168 || second == 0 && (third == 0 || third == 2)
                            || second == 88 && third == 99))
                    && !(first == 198 && (second == 18 || second == 19 || second == 51 && third == 100))
                    && !(first == 203 && second == 0 && third == 113);
        }

        int fourth = bytes[3] & 0xff;
        // Global unicast, excluding special-purpose, transition and documentation ranges.
        return (first & 0xe0) == 0x20
                && !(first == 0x20 && second == 0x01 && (third < 2 || third == 0x0d && fourth == 0xb8))
                && !(first == 0x20 && second == 0x02)
                && !(first == 0x3f && second == 0xff && third < 16);
    }

    private static BadRequestException invalidUrl() {
        return new BadRequestException("Base URL 必须是无账号、查询参数和片段的公网 HTTPS 地址");
    }
}
