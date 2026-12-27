package com.yviang.gobeyond.ai;

import com.yviang.gobeyond.ai.dto.AiConfigResponse;
import com.yviang.gobeyond.ai.dto.AiConfigTestResponse;
import com.yviang.gobeyond.ai.dto.AiConfigUpdateRequest;
import com.yviang.gobeyond.ai.dto.AiModelPreset;
import com.yviang.gobeyond.entity.AiModelConfig;
import com.yviang.gobeyond.exception.BadRequestException;
import com.yviang.gobeyond.mapper.AiModelConfigMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Duration;
import java.util.List;

/**
 * Spring AI 动态模型配置管理服务（YAML 默认配置 + MySQL ai_model_config 持久化热更新）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiConfigService {

    public static final String DEFAULT_CONFIG_KEY = "default";
    public static final String SOURCE_DATABASE = "database";
    public static final String SOURCE_DEFAULT = "default";

    private static final List<AiModelPreset> BUILTIN_PRESETS = List.of(
            new AiModelPreset("DeepSeek", "deepseek", "https://api.deepseek.com", "deepseek-chat"),
            new AiModelPreset("通义千问 DashScope", "dashscope", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
            new AiModelPreset("OpenAI", "openai", "https://api.openai.com/v1", "gpt-4o-mini"),
            new AiModelPreset("智谱 GLM", "zhipu", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash"),
            new AiModelPreset("Moonshot Kimi", "moonshot", "https://api.moonshot.cn/v1", "moonshot-v1-8k")
    );

    private final AiProperties aiProperties;
    private final AiModelConfigMapper aiModelConfigMapper;
    private final DynamicChatClientFactory dynamicChatClientFactory;

    /**
     * 获取当前生效的内部配置（含明文 apiKey，仅限服务端内部使用）
     */
    public EffectiveAiConfig getEffectiveConfig() {
        AiModelConfig dbConfig = null;
        try {
            dbConfig = aiModelConfigMapper.selectByConfigKey(DEFAULT_CONFIG_KEY);
        } catch (Exception ex) {
            log.warn("Failed to load ai_model_config from database, falling back to YAML defaults: {}", ex.getMessage());
        }

        if (dbConfig != null) {
            return EffectiveAiConfig.builder()
                    .provider(firstNonBlank(dbConfig.getProvider(), aiProperties.getProvider(), "deepseek"))
                    .baseUrl(DynamicChatClientFactory.normalizeBaseUrl(
                            firstNonBlank(dbConfig.getBaseUrl(), aiProperties.getBaseUrl(), "https://api.deepseek.com")))
                    .apiKey(trimToEmpty(dbConfig.getApiKey()))
                    .model(firstNonBlank(dbConfig.getModel(), aiProperties.getModel(), "deepseek-chat"))
                    .temperature(dbConfig.getTemperature() != null ? dbConfig.getTemperature() : defaultTemperature())
                    .maxTokens(dbConfig.getMaxTokens() != null ? dbConfig.getMaxTokens() : defaultMaxTokens())
                    .source(SOURCE_DATABASE)
                    .build();
        }

        return EffectiveAiConfig.builder()
                .provider(firstNonBlank(aiProperties.getProvider(), "deepseek"))
                .baseUrl(DynamicChatClientFactory.normalizeBaseUrl(
                        firstNonBlank(aiProperties.getBaseUrl(), "https://api.deepseek.com")))
                .apiKey(trimToEmpty(aiProperties.getApiKey()))
                .model(firstNonBlank(aiProperties.getModel(), "deepseek-chat"))
                .temperature(defaultTemperature())
                .maxTokens(defaultMaxTokens())
                .source(SOURCE_DEFAULT)
                .build();
    }

    /**
     * 获取返回前端的脱敏配置视图
     */
    public AiConfigResponse getConfigView() {
        return toResponse(getEffectiveConfig());
    }

    /**
     * 更新并持久化模型配置；未传新 apiKey 时保留现有已存 Key
     */
    public AiConfigResponse updateConfig(AiConfigUpdateRequest request) {
        if (request == null) {
            throw new BadRequestException("配置参数不能为空");
        }

        EffectiveAiConfig current = getEffectiveConfig();

        String provider = firstNonBlank(request.getProvider(), current.getProvider(), "custom");
        String rawBaseUrl = firstNonBlank(request.getBaseUrl(), current.getBaseUrl());
        String baseUrl = DynamicChatClientFactory.normalizeBaseUrl(rawBaseUrl);
        validateBaseUrl(baseUrl);

        String model = firstNonBlank(request.getModel(), current.getModel());
        if (model.isEmpty()) {
            throw new BadRequestException("模型名称不能为空");
        }

        Double temperature = request.getTemperature() != null ? request.getTemperature() : current.getTemperature();
        if (temperature == null) {
            temperature = defaultTemperature();
        }
        if (temperature < 0.0 || temperature > 2.0) {
            throw new BadRequestException("temperature 必须在 0.0 到 2.0 之间");
        }

        Integer maxTokens = request.getMaxTokens() != null ? request.getMaxTokens() : current.getMaxTokens();
        if (maxTokens == null) {
            maxTokens = defaultMaxTokens();
        }
        if (maxTokens < 64 || maxTokens > 32768) {
            throw new BadRequestException("maxTokens 必须在 64 到 32768 之间");
        }

        // 未传新 apiKey（null 或空串）时保留现有已存 Key
        String newKey = trimToEmpty(request.getApiKey());
        String effectiveApiKey = newKey.isEmpty() ? trimToEmpty(current.getApiKey()) : newKey;

        AiModelConfig entity = new AiModelConfig();
        entity.setConfigKey(DEFAULT_CONFIG_KEY);
        entity.setProvider(provider);
        entity.setBaseUrl(baseUrl);
        entity.setApiKey(effectiveApiKey);
        entity.setModel(model);
        entity.setTemperature(temperature);
        entity.setMaxTokens(maxTokens);

        aiModelConfigMapper.upsert(entity);
        dynamicChatClientFactory.invalidateCache();

        return toResponse(EffectiveAiConfig.builder()
                .provider(provider)
                .baseUrl(baseUrl)
                .apiKey(effectiveApiKey)
                .model(model)
                .temperature(temperature)
                .maxTokens(maxTokens)
                .source(SOURCE_DATABASE)
                .build());
    }

    /**
     * 重置回 application.yml 默认配置（清除数据库覆盖记录并清空动态模型缓存）
     */
    public AiConfigResponse resetConfig() {
        aiModelConfigMapper.deleteByConfigKey(DEFAULT_CONFIG_KEY);
        dynamicChatClientFactory.invalidateCache();
        return getConfigView();
    }

    /**
     * 连通性测试：未传字段回退当前已生效配置；若有效 Key 为空直接返回 ok=false
     */
    public AiConfigTestResponse testConnection(AiConfigUpdateRequest request) {
        EffectiveAiConfig current = getEffectiveConfig();

        String provider = request != null ? firstNonBlank(request.getProvider(), current.getProvider()) : current.getProvider();
        String baseUrl = DynamicChatClientFactory.normalizeBaseUrl(
                request != null ? firstNonBlank(request.getBaseUrl(), current.getBaseUrl()) : current.getBaseUrl()
        );
        String model = request != null ? firstNonBlank(request.getModel(), current.getModel()) : current.getModel();
        Double temperature = (request != null && request.getTemperature() != null) ? request.getTemperature() : current.getTemperature();
        String apiKey = (request != null && !trimToEmpty(request.getApiKey()).isEmpty())
                ? trimToEmpty(request.getApiKey())
                : trimToEmpty(current.getApiKey());

        if (apiKey.isEmpty()) {
            return AiConfigTestResponse.builder()
                    .ok(false)
                    .latencyMs(0)
                    .model(model)
                    .message("请先填写 API Key")
                    .build();
        }

        if (baseUrl.isEmpty() || (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://"))) {
            return AiConfigTestResponse.builder()
                    .ok(false)
                    .latencyMs(0)
                    .model(model)
                    .message("Base URL 格式不合法，必须以 http:// 或 https:// 开头")
                    .build();
        }

        EffectiveAiConfig probeConfig = EffectiveAiConfig.builder()
                .provider(provider)
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .model(model)
                .temperature(temperature != null ? temperature : 0.2)
                .maxTokens(16)
                .source("probe")
                .build();

        long startNanos = System.nanoTime();
        try {
            OpenAiChatModel chatModel = dynamicChatClientFactory.createEphemeralChatModel(probeConfig, Duration.ofSeconds(15));
            String reply = ChatClient.builder(chatModel).build()
                    .prompt()
                    .user("Reply OK")
                    .call()
                    .content();
            long latencyMs = Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);
            String preview = reply != null ? reply.trim() : "OK";
            if (preview.length() > 60) {
                preview = preview.substring(0, 60) + "...";
            }
            return AiConfigTestResponse.builder()
                    .ok(true)
                    .latencyMs(latencyMs)
                    .model(model)
                    .message("连接成功，模型响应：" + preview)
                    .build();
        } catch (Exception ex) {
            long latencyMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
            log.warn("AI config test failed for provider={}, baseUrl={}, model={}: {}",
                    provider, baseUrl, model, ex.getMessage());
            return AiConfigTestResponse.builder()
                    .ok(false)
                    .latencyMs(latencyMs)
                    .model(model)
                    .message("连接失败：" + sanitizeErrorMessage(ex.getMessage(), apiKey))
                    .build();
        }
    }

    /**
     * API Key 脱敏（例如 sk-****1234，短 Key 也安全脱敏）
     */
    public static String maskApiKey(String apiKey) {
        String key = trimToEmpty(apiKey);
        if (key.isEmpty()) {
            return "";
        }
        int len = key.length();
        if (len <= 4) {
            return "****";
        }
        if (len <= 8) {
            return key.substring(0, 2) + "****" + key.substring(len - 2);
        }
        return key.substring(0, 3) + "****" + key.substring(len - 4);
    }

    public static List<AiModelPreset> getPresets() {
        return BUILTIN_PRESETS;
    }

    private AiConfigResponse toResponse(EffectiveAiConfig config) {
        return AiConfigResponse.builder()
                .provider(config.getProvider())
                .baseUrl(config.getBaseUrl())
                .model(config.getModel())
                .temperature(config.getTemperature())
                .maxTokens(config.getMaxTokens())
                .apiKeyMasked(maskApiKey(config.getApiKey()))
                .hasApiKey(config.hasApiKey())
                .source(config.getSource())
                .presets(BUILTIN_PRESETS)
                .build();
    }

    private void validateBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.isEmpty()) {
            throw new BadRequestException("Base URL 不能为空");
        }
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            throw new BadRequestException("Base URL 必须以 http:// 或 https:// 开头");
        }
        try {
            URI uri = URI.create(baseUrl);
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new BadRequestException("Base URL 缺少合法主机名");
            }
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("Base URL 格式不合法");
        }
    }

    private String sanitizeErrorMessage(String rawMessage, String apiKey) {
        if (rawMessage == null || rawMessage.isBlank()) {
            return "请检查 Base URL、API Key 与模型名称是否正确";
        }
        String sanitized = rawMessage;
        if (apiKey != null && !apiKey.isEmpty()) {
            sanitized = sanitized.replace(apiKey, "***");
        }
        if (sanitized.length() > 180) {
            sanitized = sanitized.substring(0, 180) + "...";
        }
        return sanitized;
    }

    private Double defaultTemperature() {
        return aiProperties.getTemperature() != null ? aiProperties.getTemperature() : 0.7;
    }

    private Integer defaultMaxTokens() {
        return aiProperties.getMaxTokens() != null ? aiProperties.getMaxTokens() : 2048;
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) {
                return v.trim();
            }
        }
        return "";
    }
}
