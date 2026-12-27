package com.yviang.gobeyond.ai.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 开箱可用的外部大模型服务商预设
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiModelPreset {

    private String name;
    private String provider;
    private String baseUrl;
    private String model;
}
