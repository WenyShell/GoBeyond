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
 * 动态 Spring AI {@link OpenAiChatModel} 与 {@link ChatClient} 工厂组件。
 *
 * <p><b>核心职责与缓存策略</b>：</p>
 * <ul>
 *   <li>以 {@link EffectiveAiConfig#fingerprint()} 作为缓存键，在 {@link ConcurrentHashMap} 中复用
 *       {@link OpenAiChatModel} 实例，避免高频对话重复构建底层 HTTP 客户端；</li>
 *   <li>支持运行期热更新任意 OpenAI 兼容服务商（DeepSeek、通义千问 DashScope、OpenAI、智谱 GLM、Moonshot Kimi 等），
 *       配置变更时由 {@link AiConfigService} 调用 {@link #invalidateCache()} 立即失效旧实例；</li>
 *   <li>延迟初始化：无 API Key 时不创建任何远端客户端，保障本地降级模式秒级启动；</li>
 *   <li>本组件完全线程安全，日志输出严禁打印明文 {@code apiKey}。</li>
 * </ul>
 */
@Slf4j
@Component
public class DynamicChatClientFactory {

    /** 正式对话默认网络超时时间 */
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(60);

    /** 当路径为空时必须补全 {@code /v1} 前缀的已知 OpenAI 兼容主机白名单 */
    private static final Set<String> HOSTS_REQUIRING_V1_WHEN_EMPTY_PATH = Set.of(
            "api.openai.com",
            "api.moonshot.cn"
    );

    /** 配置指纹 -> OpenAiChatModel 并发安全缓存 */
    private final ConcurrentHashMap<String, OpenAiChatModel> modelCache = new ConcurrentHashMap<>();

    /**
     * 按配置指纹获取或构建缓存的 {@link OpenAiChatModel} 实例。
     *
     * @param config 当前生效的内部 AI 配置（必须包含非空 API Key）
     * @return 复用或新建的 {@link OpenAiChatModel}
     * @throws IllegalStateException 当配置为空或缺少有效 API Key 时抛出
     */
    public OpenAiChatModel getOrCreateChatModel(EffectiveAiConfig config) {
        if (config == null || !config.hasApiKey()) {
            throw new IllegalStateException("未配置有效的外部大模型 API Key");
        }
        // 先归一化 Base URL 与首尾空白，再计算指纹，防止等价配置生成重复缓存条目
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
     * 基于当前有效配置构建 Spring AI {@link ChatClient}（底层复用缓存的 {@link OpenAiChatModel}）。
     *
     * @param config 当前生效的内部 AI 配置
     * @return 可直接发起对话与工具调用的 {@link ChatClient}
     * @throws IllegalStateException 当配置缺少有效 API Key 时抛出
     */
    public ChatClient getOrCreateChatClient(EffectiveAiConfig config) {
        OpenAiChatModel chatModel = getOrCreateChatModel(config);
        return ChatClient.builder(chatModel).build();
    }

    /**
     * 构建一次性、不写入缓存的 {@link OpenAiChatModel}，专用于配置连通性探针等短超时场景，避免临时 Key 污染常驻缓存。
     *
     * @param config  临时探测配置
     * @param timeout 自定义超时时长，为 {@code null} 时回退默认 60 秒
     * @return 一次性 {@link OpenAiChatModel} 实例
     * @throws IllegalStateException 当配置缺少有效 API Key 时抛出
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
     * 清空进程内模型实例缓存（在配置更新或重置后调用）。
     */
    public void invalidateCache() {
        modelCache.clear();
    }

    /**
     * 返回当前已缓存的 {@link OpenAiChatModel} 数量（供监控与单元测试断言）。
     *
     * @return 缓存条目数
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
        // 日志仅记录非敏感元信息（provider/baseUrl/model），绝不输出 apiKey
        log.info("Building Spring AI OpenAiChatModel: provider={}, baseUrl={}, model={}",
                config.getProvider(), config.getBaseUrl(), config.getModel());
        return OpenAiChatModel.builder()
                .options(options)
                .build();
    }

    /**
     * 规范化 OpenAI 兼容协议 Base URL，消除用户粘贴配置时常见的路径拼接陷阱。
     *
     * <p>清洗规则按顺序执行：</p>
     * <ol>
     *   <li>去除末尾多余斜杠 {@code /}；</li>
     *   <li>剥离误粘贴的接口后缀 {@code /chat/completions}；</li>
     *   <li>折叠重复的 {@code /v1/v1} 路径段；</li>
     *   <li>对 OpenAI / Moonshot 等无路径域名自动补全 {@code /v1}。</li>
     * </ol>
     *
     * @param rawBaseUrl 原始 Base URL 字符串
     * @return 规范化后的 Base URL；入参为 {@code null} 或空白串时返回空串
     */
    public static String normalizeBaseUrl(String rawBaseUrl) {
        if (rawBaseUrl == null) {
            return "";
        }
        String url = rawBaseUrl.trim();
        if (url.isEmpty()) {
            return "";
        }
        // 1. 剥离尾部斜杠与误粘贴的 /chat/completions 端点路径
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        if (url.endsWith("/chat/completions")) {
            url = url.substring(0, url.length() - "/chat/completions".length());
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        // 2. 折叠重复的 /v1/v1 防止底层 SDK 再次拼接后出现 404
        while (url.endsWith("/v1/v1")) {
            url = url.substring(0, url.length() - "/v1".length());
        }

        // 3. 针对要求显式 /v1 且路径为空的已知服务商自动补全版本号
        try {
            URI uri = URI.create(url);
            String host = uri.getHost() != null ? uri.getHost().toLowerCase() : "";
            String path = uri.getPath();
            if ((path == null || path.isEmpty() || "/".equals(path))
                    && HOSTS_REQUIRING_V1_WHEN_EMPTY_PATH.contains(host)) {
                url = url + "/v1";
            }
        } catch (IllegalArgumentException ignored) {
            // 保留已清理的基础字符串，交由 AiConfigService.validateBaseUrl 统一拦截非法 URL
        }
        return url;
    }
}
