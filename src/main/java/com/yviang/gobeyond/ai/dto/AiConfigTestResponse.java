package com.yviang.gobeyond.ai.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 外部大模型连通性测试结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiConfigTestResponse {

    private boolean ok;
    private long latencyMs;
    private String model;
    private String message;
}
