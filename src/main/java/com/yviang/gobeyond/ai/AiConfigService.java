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
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.List;

/**
 * Spring AI 动态模型配置管理服务（YAML 默认配置 + MySQL {@code ai_model_config} 持久化热更新）。
 *
 * <p><b>核心职责与安全边界</b>：</p>
 * <ul>
 *   <li>读取优先级：优先读取数据库 {@code config_key='default'} 覆盖记录，读库失败或无记录时降级回退 {@link AiProperties}；</li>
 *   <li>密钥脱敏：对外统一通过 {@link AiConfigResponse} 暴露掩码（{@link #maskApiKey(String)}），绝不返回明文 API Key；</li>
 *   <li>异常清洗：连通性测试失败时仅返回固定提示或 HTTP 状态码，不回显底层异常详情；</li>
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
    private static final String KEY_MASK = "****";

    /** 内置主流 OpenAI 兼容服务商预设列表 */
    private static final List<AiModelPreset> BUILTIN_PRESETS = List.of(
            new AiModelPreset("DeepSeek", "deepseek", "https://api.deepseek.com", AiProperties.DEEPSEEK_DEFAULT_MODEL),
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
        try {
            return readEffectiveConfig();
        } catch (RuntimeException ex) {
            log.warn("无法读取已保存的 AI 配置，使用默认配置");
            return defaultConfig();
        }
    }

    private EffectiveAiConfig readEffectiveConfig() {
        AiModelConfig stored;
        try {
            stored = aiModelConfigMapper.selectByConfigKey(DEFAULT_CONFIG_KEY);
        } catch (RuntimeException ex) {
            throw new IllegalStateException("无法读取已保存的 AI 配置");
        }
        EffectiveAiConfig defaults = defaultConfig();
        if (stored == null) {
            return defaults;
        }
        String storedKey = trimToEmpty(stored.getApiKey());
        // A stored credential belongs to the stored address, even if that address is missing.
        String baseUrl = storedKey.isEmpty() ? firstNonBlank(stored.getBaseUrl(), defaults.getBaseUrl()) : stored.getBaseUrl();
        return EffectiveAiConfig.builder()
                .provider(firstNonBlank(stored.getProvider(), defaults.getProvider()))
                .baseUrl(DynamicChatClientFactory.normalizeBaseUrl(baseUrl))
                .apiKey(storedKey)
                .model(firstNonBlank(stored.getModel(), defaults.getModel()))
                .temperature(stored.getTemperature() != null ? stored.getTemperature() : defaults.getTemperature())
                .maxTokens(stored.getMaxTokens() != null ? stored.getMaxTokens() : defaults.getMaxTokens())
                .source(SOURCE_DATABASE)
                .build();
    }

    private EffectiveAiConfig defaultConfig() {
        String key = trimToEmpty(aiProperties.getApiKey());
        String baseUrl = key.isEmpty() ? firstNonBlank(aiProperties.getBaseUrl(), "https://api.deepseek.com") : aiProperties.getBaseUrl();
        return EffectiveAiConfig.builder()
                .provider(firstNonBlank(aiProperties.getProvider(), "deepseek"))
                .baseUrl(DynamicChatClientFactory.normalizeBaseUrl(baseUrl))
                .apiKey(key)
                .model(firstNonBlank(aiProperties.getModel(), AiProperties.DEEPSEEK_DEFAULT_MODEL))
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
     * <p>地址不变且未传入新的 {@code apiKey}（{@code null} 或空白串）时保留当前已存 Key；
     * 更改 Base URL 时必须提供新地址对应的 API Key，避免把旧地址凭据泄露到新服务商。</p>
     *
     * @param request 更新配置请求体
     * @return 持久化后的脱敏配置视图
     * @throws BadRequestException 当请求为空、Base URL 非法、切换地址缺少新 Key、模型名为空或温度/Token 参数越界时抛出
     */
    public synchronized AiConfigResponse updateConfig(AiConfigUpdateRequest request) {
        if (request == null) {
            throw new BadRequestException("配置参数不能为空");
        }

        EffectiveAiConfig current = readEffectiveConfig();
        AiEndpoint endpoint = AiEndpoint.parse(firstNonBlank(request.getBaseUrl(), current.getBaseUrl()));
        String effectiveApiKey = resolveApiKey(current, endpoint, request.getApiKey());

        String provider = firstNonBlank(request.getProvider(), current.getProvider(), "custom");

        String model = firstNonBlank(request.getModel(), current.getModel());
        if (model.isEmpty()) {
            throw new BadRequestException("模型名称不能为空");
        }

        Double temperature = request.getTemperature() != null ? request.getTemperature() : current.getTemperature();
        if (temperature == null) {
            temperature = defaultTemperature();
        }
        if (!Double.isFinite(temperature) || temperature < 0.0 || temperature > 2.0) {
            throw new BadRequestException("temperature 必须在 0.0 到 2.0 之间");
        }

        Integer maxTokens = request.getMaxTokens() != null ? request.getMaxTokens() : current.getMaxTokens();
        if (maxTokens == null) {
            maxTokens = defaultMaxTokens();
        }
        if (maxTokens < 64 || maxTokens > 32768) {
            throw new BadRequestException("maxTokens 必须在 64 到 32768 之间");
        }

        AiModelConfig entity = new AiModelConfig();
        entity.setConfigKey(DEFAULT_CONFIG_KEY);
        entity.setProvider(provider);
        entity.setBaseUrl(endpoint.baseUrl());
        entity.setApiKey(effectiveApiKey);
        entity.setModel(model);
        entity.setTemperature(temperature);
        entity.setMaxTokens(maxTokens);

        try {
            aiModelConfigMapper.upsert(entity);
        } catch (RuntimeException ex) {
            throw new IllegalStateException("保存 AI 配置失败");
        }
        // 配置变更后立即清空模型缓存，确保下一次对话立即按新配置键重建 ChatModel
        dynamicChatClientFactory.invalidateCache();

        return toResponse(EffectiveAiConfig.builder()
                .provider(provider)
                .baseUrl(endpoint.baseUrl())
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
    public synchronized AiConfigResponse resetConfig() {
        EffectiveAiConfig defaults = defaultConfig();
        AiEndpoint.parse(defaults.getBaseUrl());
        try {
            aiModelConfigMapper.deleteByConfigKey(DEFAULT_CONFIG_KEY);
        } catch (RuntimeException ex) {
            throw new IllegalStateException("重置 AI 配置失败");
        }
        dynamicChatClientFactory.invalidateCache();
        return toResponse(defaults);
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
        if (request == null) {
            request = new AiConfigUpdateRequest();
        }
        EffectiveAiConfig current = readEffectiveConfig();
        AiEndpoint endpoint;
        String apiKey;
        try {
            endpoint = AiEndpoint.parse(firstNonBlank(request.getBaseUrl(), current.getBaseUrl()));
            apiKey = resolveApiKey(current, endpoint, request.getApiKey());
        } catch (BadRequestException ex) {
            return testResponse(false, 0, null, ex.getMessage());
        }
        if (apiKey.isEmpty()) {
            return testResponse(false, 0, null, "请先填写 API Key");
        }

        EffectiveAiConfig probeConfig = EffectiveAiConfig.builder()
                .provider(firstNonBlank(request.getProvider(), current.getProvider()))
                .baseUrl(endpoint.baseUrl())
                .apiKey(apiKey)
                .model(firstNonBlank(request.getModel(), current.getModel()))
                .temperature(request.getTemperature() != null ? request.getTemperature() : current.getTemperature())
                .maxTokens(16)
                .source("probe")
                .build();

        long startNanos = System.nanoTime();
        String safeModel = current.redactApiKey(probeConfig.redactApiKey(probeConfig.getModel()));
        try {
            OpenAiChatModel chatModel = dynamicChatClientFactory.createEphemeralChatModel(probeConfig, Duration.ofSeconds(15));
            String content = ChatClient.builder(chatModel).build()
                    .prompt()
                    .user("Reply OK")
                    .call()
                    .content();
            long latencyMs = Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);
            if (!StringUtils.hasText(content)) {
                return testResponse(false, latencyMs, safeModel, "AI 服务已响应，但未生成可用的文本");
            }
            return testResponse(true, latencyMs, safeModel, "连接成功");
        } catch (Exception ex) {
            long latencyMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
            String message = AiProviderHttpClient.probeFailureMessage(ex);
            log.warn("AI 配置连通性测试失败：{}", message);
            return testResponse(false, latencyMs, safeModel, message);
        }
    }

    /**
     * 对 API Key 执行前端展示级脱敏（固定掩码，杜绝长短密钥指纹侧信道）。
     *
     * @param apiKey 原始明文 API Key
     * @return 脱敏掩码字符串；为空时返回空串
     */
    public static String maskApiKey(String apiKey) {
        return trimToEmpty(apiKey).isEmpty() ? "" : KEY_MASK;
    }

    private static AiConfigTestResponse testResponse(boolean ok, long latencyMs, String model, String message) {
        return AiConfigTestResponse.builder().ok(ok).latencyMs(latencyMs).model(model).message(message).build();
    }

    private AiConfigResponse toResponse(EffectiveAiConfig config) {
        return AiConfigResponse.builder()
                .provider(config.redactApiKey(config.getProvider()))
                .baseUrl(config.redactApiKey(safeBaseUrl(config.getBaseUrl())))
                .model(config.redactApiKey(config.getModel()))
                .temperature(config.getTemperature())
                .maxTokens(config.getMaxTokens())
                .apiKeyMasked(maskApiKey(config.getApiKey()))
                .hasApiKey(config.hasApiKey())
                .source(config.getSource())
                .presets(BUILTIN_PRESETS)
                .build();
    }

    private static String resolveApiKey(EffectiveAiConfig current, AiEndpoint target, String supplied) {
        String currentKey = trimToEmpty(current.getApiKey());
        String newKey = trimToEmpty(supplied);
        if (KEY_MASK.equals(newKey)) {
            newKey = "";
        }
        if (!target.baseUrl().equals(safeBaseUrl(current.getBaseUrl()))
                && (newKey.isEmpty() || newKey.equals(currentKey))) {
            throw new BadRequestException("更改 Base URL 时，请提供新地址对应的 API Key");
        }
        if (!newKey.isEmpty() && !newKey.chars().allMatch(character -> character >= 33 && character <= 126)) {
            throw new BadRequestException("API Key 格式不合法");
        }
        return newKey.isEmpty() ? currentKey : newKey;
    }

    private static String safeBaseUrl(String raw) {
        try {
            return AiEndpoint.parse(raw).baseUrl();
        } catch (BadRequestException ex) {
            return "";
        }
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
