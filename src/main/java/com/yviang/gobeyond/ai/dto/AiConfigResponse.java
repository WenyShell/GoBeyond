package com.yviang.gobeyond.ai.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 返回给前端的脱敏模型配置视图（绝不含明文 apiKey）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiConfigResponse {

    private String provider;
    private String baseUrl;
    private String model;
    private Double temperature;
    private Integer maxTokens;
    private String apiKeyMasked;
    private boolean hasApiKey;
    private String source;
    private List<AiModelPreset> presets;
}
