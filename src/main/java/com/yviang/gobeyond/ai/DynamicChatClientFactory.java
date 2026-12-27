package com.yviang.gobeyond.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 动态 Spring AI OpenAiChatModel & ChatClient 工厂。
 * <p>
 * 按有效配置指纹缓存 OpenAiChatModel，支持在运行期热更新外部 OpenAI 兼容模型（DeepSeek、通义千问 DashScope、
 * OpenAI、智谱 GLM、Moonshot Kimi 等），无需重启应用；且无外部 API Key 时不提前初始化模型，保障秒级启动。
 */
@Slf4j
@Component
public class DynamicChatClientFactory {

    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(60);
    private static final Set<String> HOSTS_REQUIRING_V1_WHEN_EMPTY_PATH = Set.of(
            "api.openai.com",
            "api.moonshot.cn"
    );

    private final ConcurrentHashMap<String, OpenAiChatModel> modelCache = new ConcurrentHashMap<>();

    /**
     * 获取或构建缓存的 OpenAiChatModel
     */
    public OpenAiChatModel getOrCreateChatModel(EffectiveAiConfig config) {
        if (config == null || !config.hasApiKey()) {
            throw new IllegalStateException("未配置有效的外部大模型 API Key");
        }
        String normalizedBaseUrl = normalizeBaseUrl(config.getBaseUrl());
        EffectiveAiConfig normalized = EffectiveAiConfig.builder()
                .provider(config.getProvider())
                .baseUrl(normalizedBaseUrl)
                .apiKey(config.getApiKey().trim())
                .model(config.getModel())
                .temperature(config.getTemperature())
                .maxTokens(config.getMaxTokens())
                .source(config.getSource())
                .build();

        return modelCache.computeIfAbsent(normalized.fingerprint(), key -> buildChatModel(normalized, DEFAULT_TIMEOUT));
    }

    /**
     * 基于当前有效配置构建 Spring AI ChatClient
     */
    public ChatClient getOrCreateChatClient(EffectiveAiConfig config) {
        OpenAiChatModel chatModel = getOrCreateChatModel(config);
        return ChatClient.builder(chatModel).build();
    }

    /**
     * 构建一次性（不进缓存）OpenAiChatModel，用于配置连通性测试等短超时场景
     */
    public OpenAiChatModel createEphemeralChatModel(EffectiveAiConfig config, Duration timeout) {
        if (config == null || !config.hasApiKey()) {
            throw new IllegalStateException("未配置有效的外部大模型 API Key");
        }
        EffectiveAiConfig normalized = EffectiveAiConfig.builder()
                .provider(config.getProvider())
                .baseUrl(normalizeBaseUrl(config.getBaseUrl()))
                .apiKey(config.getApiKey().trim())
                .model(config.getModel())
                .temperature(config.getTemperature())
                .maxTokens(config.getMaxTokens())
                .source(config.getSource())
                .build();
        return buildChatModel(normalized, timeout != null ? timeout : DEFAULT_TIMEOUT);
    }

    /**
     * 清空缓存（配置更新或重置后调用）
     */
    public void invalidateCache() {
        modelCache.clear();
    }

    /**
     * 当前缓存条目数（便于监控与测试）
     */
    public int getCacheSize() {
        return modelCache.size();
    }

    private OpenAiChatModel buildChatModel(EffectiveAiConfig config, Duration timeout) {
        OpenAiChatOptions.Builder optionsBuilder = OpenAiChatOptions.builder()
                .baseUrl(config.getBaseUrl())
                .apiKey(config.getApiKey())
                .model(config.getModel())
                .timeout(timeout)
                .maxRetries(1);

        if (config.getTemperature() != null) {
            optionsBuilder.temperature(config.getTemperature());
        }
        if (config.getMaxTokens() != null && config.getMaxTokens() > 0) {
            optionsBuilder.maxTokens(config.getMaxTokens());
        }

        OpenAiChatOptions options = optionsBuilder.build();
        log.info("Building Spring AI OpenAiChatModel: provider={}, baseUrl={}, model={}",
                config.getProvider(), config.getBaseUrl(), config.getModel());
        return OpenAiChatModel.builder()
                .options(options)
                .build();
    }

    /**
     * 规范化 OpenAI 兼容协议 Base URL，防止尾部斜杠、重复 /v1/v1 或误粘贴 /chat/completions 导致路径错误。
     */
    public static String normalizeBaseUrl(String rawBaseUrl) {
        if (rawBaseUrl == null) {
            return "";
        }
        String url = rawBaseUrl.trim();
        if (url.isEmpty()) {
            return "";
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        if (url.endsWith("/chat/completions")) {
            url = url.substring(0, url.length() - "/chat/completions".length());
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        while (url.endsWith("/v1/v1")) {
            url = url.substring(0, url.length() - "/v1".length());
        }

        try {
            URI uri = URI.create(url);
            String host = uri.getHost() != null ? uri.getHost().toLowerCase() : "";
            String path = uri.getPath();
            if ((path == null || path.isEmpty() || "/".equals(path))
                    && HOSTS_REQUIRING_V1_WHEN_EMPTY_PATH.contains(host)) {
                url = url + "/v1";
            }
        } catch (IllegalArgumentException ignored) {
            // 保留已清理的基础字符串，由上层校验拦截非法 URL
        }
        return url;
    }
}
