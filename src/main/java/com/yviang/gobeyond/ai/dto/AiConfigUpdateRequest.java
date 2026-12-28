package com.yviang.gobeyond.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.ToString;

/**
 * 更新外部大模型配置或发起连通性测试的请求体。
 *
 * <p>支持增量字段更新：当 {@link #apiKey} 为 {@code null} 或空白串时，服务端保留数据库/默认配置中已存在的 API Key。</p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AiConfigUpdateRequest {

    /** 模型服务商标识（可选，缺省时沿用当前配置） */
    private String provider;

    /** OpenAI 兼容接口 Base URL（需以 {@code http://} 或 {@code https://} 开头，服务端自动规范化路径） */
    private String baseUrl;
    @ToString.Exclude
    /** 新的明文 API Key（可选；留空表示保留原已保存 Key，服务端仅持久化而不回传明文） */
    private String apiKey;

    /** 目标对话模型名称（如 {@code deepseek-chat}、{@code qwen-plus}、{@code gpt-4o-mini}） */
    private String model;

    /** 采样温度参数（合法范围 {@code [0.0, 2.0]}，可选） */
    private Double temperature;

    /** 单次生成最大 Token 数（合法范围 {@code [64, 32768]}，可选） */
    private Integer maxTokens;
}
