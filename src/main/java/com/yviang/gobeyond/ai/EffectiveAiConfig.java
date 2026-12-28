package com.yviang.gobeyond.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * 服务端内部使用的生效大模型配置快照。
 *
 * <p><b>安全约束</b>：本对象包含明文 {@link #apiKey}，仅供 {@link AiConfigService}、{@link DynamicChatClientFactory}
 * 与 {@link AiAssistantService} 在服务端内部流转，严禁直接序列化返回给前端或打印到日志中。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EffectiveAiConfig {

    /** 模型服务商标识 */
    private String provider;

    /** 规范化后的 OpenAI 兼容 Base URL */
    private String baseUrl;
    @ToString.Exclude
    /** 明文 API Key（敏感信息，禁止外泄） */
    private String apiKey;

    /** 模型名称 */
    private String model;

    /** 采样温度参数 */
    private Double temperature;

    /** 最大生成 Token 数 */
    private Integer maxTokens;

    /** 配置来源：{@code database}、{@code default} 或临时探测 {@code probe} */
    private String source;

    /**
     * 判断当前配置是否具备非空 API Key。
     *
     * @return 当 {@link #apiKey} 非空且非空白串时返回 {@code true}
     */
    public boolean hasApiKey() {
        return apiKey != null && !apiKey.trim().isEmpty();
    }

    /**
     * 生成用于 {@link DynamicChatClientFactory} 缓存索引的配置指纹。
     *
     * <p>只要 {@code baseUrl / apiKey / model / temperature / maxTokens} 任一核心推理参数发生变化，
     * 指纹即随之变化，确保无需重启即可热切换底层 {@code OpenAiChatModel} 实例。</p>
     *
     * @return 由核心推理参数拼接而成的配置指纹字符串
     */
    public String fingerprint() {
        return String.join("|",
                safe(baseUrl),
                safe(apiKey),
                safe(model),
                String.valueOf(temperature),
                String.valueOf(maxTokens));
    }

    private String safe(String v) {
        return v == null ? "" : v.trim();
    }

    String redactApiKey(String value) {
        return value != null && hasApiKey() ? value.replace(apiKey.trim(), "****") : value;
    }
}
