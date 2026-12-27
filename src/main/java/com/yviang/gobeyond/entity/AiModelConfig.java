package com.yviang.gobeyond.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Spring AI 动态模型配置实体（对应 ai_model_config 表）
 */
@Data
public class AiModelConfig {

    private Long id;
    private String configKey;
    private String provider;
    private String baseUrl;
    private String apiKey;
    private String model;
    private Double temperature;
    private Integer maxTokens;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
