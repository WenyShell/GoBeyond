package com.yviang.gobeyond.ai;

import com.openai.azure.AzureUrlPathMode;
import com.openai.azure.credential.AzureApiKeyCredential;
import com.openai.client.OpenAIClient;
import com.openai.client.OpenAIClientImpl;
import com.openai.core.ClientOptions;
import com.openai.core.LogLevel;
import com.openai.core.http.HttpClient;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 动态 Spring AI {@link OpenAiChatModel} 与 {@link ChatClient} 工厂组件。
 *
 * <p><b>核心职责与缓存策略</b>：</p>
 * <ul>
 *   <li>以经 {@link AiEndpoint#parse(String)} 校验归一化的 {@link ModelKey} 作为缓存键，单槽位复用
 *       {@link OpenAiChatModel} 实例，避免重复构建底层 HTTP 客户端与多份明文凭据常驻内存；</li>
 *   <li>支持运行期热更新任意 OpenAI 兼容服务商（DeepSeek、通义千问 DashScope、OpenAI、智谱 GLM、Moonshot Kimi 等），
 *       配置变更时由 {@link AiConfigService} 调用 {@link #invalidateCache()} 立即失效旧实例；</li>
 *   <li>延迟初始化：无 API Key 时不创建任何远端客户端，保障本地降级模式秒级启动；</li>
 *   <li>本组件完全线程安全，日志输出严禁打印明文 {@code apiKey}。</li>
 * </ul>
 */
@Component
public class DynamicChatClientFactory {

    /** 正式对话默认网络超时时间 */
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(60);

    /** 当路径为空时必须补全 {@code /v1} 前缀的已知 OpenAI 兼容主机白名单 */
    private static final Set<String> HOSTS_REQUIRING_V1_WHEN_EMPTY_PATH = Set.of(
            "api.openai.com",
            "api.moonshot.cn"
    );

    /** 单槽位配置缓存：仅保留当前生效一套 OpenAiChatModel，避免多份明文凭据常驻内存 */
    private ModelKey cachedKey;
    private OpenAiChatModel cachedModel;

    /**
     * 按配置指纹获取或构建缓存的 {@link OpenAiChatModel} 实例。
     *
     * @param config 当前生效的内部 AI 配置（必须包含非空 API Key）
     * @return 复用或新建的 {@link OpenAiChatModel}
     * @throws IllegalStateException 当配置为空或缺少有效 API Key 时抛出
     */
    public synchronized OpenAiChatModel getOrCreateChatModel(EffectiveAiConfig config) {
        ModelKey key = ModelKey.from(config);
        if (!key.equals(cachedKey)) {
            cachedModel = buildChatModel(key, DEFAULT_TIMEOUT);
            cachedKey = key;
        }
        return cachedModel;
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
        ModelKey key = ModelKey.from(config);
        Duration effectiveTimeout = timeout != null ? timeout : DEFAULT_TIMEOUT;
        return buildChatModel(key, effectiveTimeout);
    }

    /**
     * 清空进程内模型实例缓存（在配置更新或重置后调用）。
     */
    public synchronized void invalidateCache() {
        cachedKey = null;
        cachedModel = null;
    }

    /**
     * 返回当前已缓存的 {@link OpenAiChatModel} 数量（供监控与单元测试断言）。
     *
     * @return 缓存条目数
     */
    public synchronized int getCacheSize() {
        return cachedModel == null ? 0 : 1;
    }

    private static OpenAiChatModel buildChatModel(ModelKey key, Duration timeout) {
        return buildChatModel(key, timeout, new AiProviderHttpClient(key.endpoint().requestUrl(key.model()), timeout));
    }

    static OpenAiChatModel buildChatModel(ModelKey key, Duration timeout, HttpClient transport) {
        ClientOptions.Builder clientOptions = ClientOptions.builder()
                .httpClient(transport)
                .baseUrl(key.endpoint().baseUrl())
                .timeout(timeout)
                .maxRetries(0)
                .logLevel(LogLevel.OFF)
                .disableTelemetry(true);
        if (key.endpoint().usesAzureLegacyRouting()) {
            clientOptions.credential(AzureApiKeyCredential.create(key.apiKey()))
                    .azureUrlPathMode(AzureUrlPathMode.LEGACY).azureServiceVersion(AiEndpoint.AZURE_LEGACY_VERSION);
        } else {
            clientOptions.apiKey(key.apiKey());
        }
        OpenAIClient client = new OpenAIClientImpl(clientOptions.build());
        OpenAiChatOptions.Builder optionsBuilder = OpenAiChatOptions.builder()
                .model(key.model());

        if (key.temperature() != null) {
            optionsBuilder.temperature(key.temperature());
        }
        if (key.maxTokens() != null && key.maxTokens() > 0) {
            optionsBuilder.maxTokens(key.maxTokens());
        }
        if (key.endpoint().isOfficialDeepSeekChat() && AiProperties.DEEPSEEK_DEFAULT_MODEL.equals(key.model())) {
            // Flash defaults to thinking mode, which can consume the entire connectivity probe budget.
            optionsBuilder.extraBody(Map.of("thinking", Map.of("type", "disabled")));
        }

        return OpenAiChatModel.builder()
                .options(optionsBuilder.build())
                .openAiClient(client)
                .openAiClientAsync(client.async())
                .build();
    }

    record ModelKey(AiEndpoint endpoint, String apiKey, String model, Double temperature, Integer maxTokens) {
        static ModelKey from(EffectiveAiConfig config) {
            if (config == null || !config.hasApiKey()) {
                throw new IllegalStateException("未配置有效的外部大模型 API Key");
            }
            return new ModelKey(AiEndpoint.parse(config.getBaseUrl()), config.getApiKey().trim(),
                    config.getModel(), config.getTemperature(), config.getMaxTokens());
        }

        @Override
        public String toString() {
            return "AI client configuration";
        }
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
            String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : "";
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
