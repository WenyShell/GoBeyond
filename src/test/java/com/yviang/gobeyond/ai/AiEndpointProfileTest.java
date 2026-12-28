package com.yviang.gobeyond.ai;

import com.yviang.gobeyond.exception.BadRequestException;
import okhttp3.Dns;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 专用验收 profile 下的端点校验行为：默认与其他 profile 拒绝回环地址，验收 profile 放行回环 mock baseUrl。
 */
class AiEndpointProfileTest {

    @BeforeEach
    void clearPolicy() {
        AiEndpointPolicy.reset();
    }

    @AfterEach
    void restoreStrictDefaults() {
        AiEndpointPolicy.reset();
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://127.0.0.1:18080/v1", "https://localhost:18080/v1", "https://[::1]:18080/v1",
            "https://mock.localhost:18080/v1", "http://127.0.0.1:18080/v1", "http://localhost:18080/v1"})
    void defaultProfileRejectsLoopbackBaseUrls(String baseUrl) {
        assertFalse(AiEndpointPolicy.allowsLocalMockEndpoints());
        assertThrows(BadRequestException.class, () -> AiEndpoint.parse(baseUrl));
    }

    @ParameterizedTest
    @ValueSource(strings = {"local", "prod", "test"})
    void otherProfilesKeepRejectingLoopbackBaseUrls(String profile) {
        AiEndpointPolicy.configure(List.of(profile), null);
        assertFalse(AiEndpointPolicy.allowsLocalMockEndpoints());
        assertThrows(BadRequestException.class, () -> AiEndpoint.parse("https://127.0.0.1:18080/v1"));
        assertThrows(BadRequestException.class, () -> AiEndpoint.parse("http://localhost:18080/v1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"acceptance", "mock-ai"})
    void acceptanceProfileAllowsLoopbackMockBaseUrls(String profile) {
        AiEndpointPolicy.configure(List.of(profile), null);
        assertTrue(AiEndpointPolicy.allowsLocalMockEndpoints());

        AiEndpoint https = AiEndpoint.parse("https://127.0.0.1:18080/v1");
        assertEquals("https://127.0.0.1:18080/v1", https.baseUrl());
        assertEquals("https://127.0.0.1:18080/v1/chat/completions", https.completionsUrl().toString());

        assertEquals("https://localhost:18080/v1", AiEndpoint.parse("https://localhost:18080/v1").baseUrl());
        assertEquals("https://[::1]:18080/v1", AiEndpoint.parse("https://[::1]:18080/v1").baseUrl());
        assertEquals("https://mock.localhost:18080/v1", AiEndpoint.parse("https://mock.localhost:18080/v1").baseUrl());
        assertEquals("http://127.0.0.1:18080/v1", AiEndpoint.parse("http://127.0.0.1:18080/v1").baseUrl());
        assertEquals("http://localhost:18080/v1", AiEndpoint.parse("http://localhost:18080/v1").baseUrl());
    }

    @Test
    void acceptanceProfileStillRejectsPrivateLinkLocalAndMetadataAddresses() {
        AiEndpointPolicy.configure(List.of("acceptance"), null);
        for (String baseUrl : List.of("https://10.1.2.3/v1", "https://192.168.1.10/v1", "https://172.16.0.5/v1",
                "https://169.254.169.254/v1", "https://100.64.0.1/v1", "https://[fe80::1]/v1")) {
            assertThrows(BadRequestException.class, () -> AiEndpoint.parse(baseUrl), baseUrl);
        }
    }

    @Test
    void acceptanceProfileKeepsRejectingNonLoopbackPlainHttpAndMalformedUrls() {
        AiEndpointPolicy.configure(List.of("acceptance"), null);
        for (String baseUrl : List.of("http://provider.example/v1", "http://10.1.2.3/v1",
                "https://127.0.0.1:18080/v1?optional=true", "https://127.0.0.1:18080/v1#section",
                "https://user@127.0.0.1:18080/v1", "https://127.0.0.1:0/v1", "")) {
            assertThrows(BadRequestException.class, () -> AiEndpoint.parse(baseUrl), baseUrl);
        }
    }

    @Test
    void acceptanceProfileNamesAreConfigurable() {
        AiEndpointPolicy.configure(List.of("staging-acceptance"), "staging-acceptance");
        assertTrue(AiEndpointPolicy.allowsLocalMockEndpoints());

        AiEndpointPolicy.configure(List.of("acceptance"), "staging-acceptance");
        assertFalse(AiEndpointPolicy.allowsLocalMockEndpoints());
    }

    @Test
    void defaultProfileDnsGuardRejectsLoopbackWhileAcceptanceProfileAllowsIt() throws Exception {
        Dns resolver = host -> List.of(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}));

        assertThrows(UnknownHostException.class, () -> AiEndpoint.resolvePublicAddresses(resolver, "mock.localhost"));

        AiEndpointPolicy.configure(List.of("acceptance"), null);
        assertEquals(List.of(InetAddress.getByAddress(new byte[]{127, 0, 0, 1})),
                AiEndpoint.resolvePublicAddresses(resolver, "mock.localhost"));

        Dns privateResolver = host -> List.of(InetAddress.getByAddress(new byte[]{10, 0, 0, 1}));
        assertThrows(UnknownHostException.class, () -> AiEndpoint.resolvePublicAddresses(privateResolver, "mock.localhost"));
    }
}
