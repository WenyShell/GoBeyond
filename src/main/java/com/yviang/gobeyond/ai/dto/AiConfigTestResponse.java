package com.yviang.gobeyond.ai.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 外部大模型连通性测试结果响应体（供 {@code POST /api/ai/config/test} 返回）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiConfigTestResponse {

    /** 探针请求是否成功收到模型回复 */
    private boolean ok;

    /** 本次探针耗时（毫秒；未发起网络请求时为 0） */
    private long latencyMs;

    /** 实际参与测试的模型名称 */
    private String model;

    /** 面向用户的测试结果说明（失败场景已经过 API Key 脱敏处理） */
    private String message;
}
