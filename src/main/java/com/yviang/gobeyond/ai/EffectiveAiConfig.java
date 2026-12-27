package com.yviang.gobeyond.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 内部使用的有效模型配置（含明文 API Key，绝不直接序列化返回前端）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EffectiveAiConfig {

    private String provider;
    private String baseUrl;
    private String apiKey;
    private String model;
    private Double temperature;
    private Integer maxTokens;
    private String source;

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.trim().isEmpty();
    }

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
}
