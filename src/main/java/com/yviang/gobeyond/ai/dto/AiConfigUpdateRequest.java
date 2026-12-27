package com.yviang.gobeyond.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * 更新外部大模型配置请求体
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AiConfigUpdateRequest {

    private String provider;
    private String baseUrl;
    private String apiKey;
    private String model;
    private Double temperature;
    private Integer maxTokens;
}
