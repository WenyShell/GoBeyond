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
 * Spring AI 动态模型配置管理服务（YAML 默认配置 + MySQL {@code ai_model_config} 持久化热更新）。
 *
 * <p><b>核心职责与安全边界</b>：</p>
 * <ul>
 *   <li>读取优先级：优先读取数据库 {@code config_key='default'} 覆盖记录，读库失败或无记录时降级回退 {@link AiProperties}；</li>
 *   <li>密钥脱敏：对外统一通过 {@link AiConfigResponse} 暴露掩码（{@link #maskApiKey(String)}），绝不返回明文 API Key；</li>
 *   <li>异常清洗：连通性测试失败时强制剥离异常文本中可能回显的明文 Key（{@link #sanitizeErrorMessage(String, String)}）；</li>
 *   <li>热更新联动：每次更新或重置持久化后立即触发 {@link DynamicChatClientFactory#invalidateCache()} 清理旧模型缓存。</li>
 * </ul>
 *
 * <p>本服务本身无可变实例状态，依赖组件均线程安全，可安全用于高并发 Web 请求。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiConfigService {

    /** 数据库中默认全局模型配置的主键标识 */
    public static final String DEFAULT_CONFIG_KEY = "default";

    /** 配置来源枚举值：来自 MySQL 持久化覆盖 */
    public static final String SOURCE_DATABASE = "database";

    /** 配置来源枚举值：来自 application.yml 默认属性 */
    public static final String SOURCE_DEFAULT = "default";

    /** 内置主流 OpenAI 兼容服务商预设列表 */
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
     * 获取当前生效的内部模型配置快照（含明文 {@code apiKey}，仅限服务端内部使用）。
     *
     * <p>若数据库查询发生异常（例如表尚未初始化或瞬断），自动捕获并回退到 YAML 默认配置，保证对话链路可用。</p>
     *
     * @return 当前生效的内部配置对象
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
     * 获取面向前端展示的脱敏模型配置视图。
     *
     * @return 脱敏后的配置响应体（不含明文 Key）
     */
    public AiConfigResponse getConfigView() {
        return toResponse(getEffectiveConfig());
    }

    /**
     * 校验、更新并持久化外部大模型配置，同时失效动态模型缓存以实现零重启热切换。
     *
     * <p>若请求中未传入新的 {@code apiKey}（{@code null} 或空白串），自动保留当前已存 Key，方便前端只调整模型或温度参数。</p>
     *
     * @param request 更新配置请求体
     * @return 持久化后的脱敏配置视图
     * @throws BadRequestException 当请求为空、Base URL 非法、模型名为空或温度/Token 参数越界时抛出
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

        // 未传新 apiKey（null 或空串）时沿用已有 Key，防止前端表单留空导致误清空密钥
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
        // 配置变更后立即清空模型缓存，确保下一次对话立即按新指纹重建 ChatModel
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
     * 重置回 {@code application.yml} 默认配置（删除数据库覆盖行并清空动态模型缓存）。
     *
     * @return 重置后的脱敏默认配置视图
     */
    public AiConfigResponse resetConfig() {
        aiModelConfigMapper.deleteByConfigKey(DEFAULT_CONFIG_KEY);
        dynamicChatClientFactory.invalidateCache();
        return getConfigView();
    }

    /**
     * 执行外部大模型连通性探针测试（使用 15 秒短超时的一次性模型实例，不污染正式缓存）。
     *
     * <p>请求中未提供的字段自动回退到当前已生效配置；若最终有效 Key 为空则不发起外网请求，直接返回 {@code ok=false}。</p>
     *
     * @param request 可选的待测配置参数；为 {@code null} 时直接测试当前已保存配置
     * @return 连通性测试结果（含耗时、模型名及脱敏提示文案）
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
            // 仅记录脱敏后的错误信息，避免底层 HTTP 客户端异常将 API Key 写入日志
            String safeErr = sanitizeErrorMessage(ex.getMessage(), apiKey);
            log.warn("AI config test failed for provider={}, baseUrl={}, model={}: {}",
                    provider, baseUrl, model, safeErr);
            return AiConfigTestResponse.builder()
                    .ok(false)
                    .latencyMs(latencyMs)
                    .model(model)
                    .message("连接失败：" + safeErr)
                    .build();
        }
    }

    /**
     * 对 API Key 执行前端展示级脱敏（例如 {@code sk-****1234}），兼顾超短 Key 与空串边界。
     *
     * @param apiKey 原始明文 API Key
     * @return 脱敏掩码字符串；为空时返回空串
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

    /**
     * 获取内置主流大模型服务商预设列表。
     *
     * @return 不可变预设列表
     */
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

    /**
     * 清洗异常信息中的明文 API Key 并截断长度，防止敏感凭据随错误提示回传前端。
     */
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
