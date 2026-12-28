package com.yviang.gobeyond.ai.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 返回给前端的脱敏模型配置视图。
 *
 * <p><b>安全约束</b>：本 DTO 严禁包含明文 {@code apiKey} 字段，仅暴露掩码 {@link #apiKeyMasked} 与存在标记 {@link #hasApiKey}。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiConfigResponse {

    /** 模型服务商标识（如 {@code deepseek}、{@code dashscope}、{@code openai}、{@code zhipu}、{@code moonshot}） */
    private String provider;

    /** 规范化后的 OpenAI 兼容协议 Base URL */
    private String baseUrl;

    /** 当前生效的模型名称 */
    private String model;

    /** 采样温度参数（范围 {@code [0.0, 2.0]}） */
    private Double temperature;

    /** 单次回复最大 Token 数（范围 {@code [64, 32768]}） */
    private Integer maxTokens;

    /** 脱敏后的 API Key 掩码（如 {@code sk-****1234}，未配置时为空串） */
    private String apiKeyMasked;

    /** 当前是否已配置有效 API Key（决定对话是否走真实 Spring AI 模式） */
    private boolean hasApiKey;

    /** 当前配置来源：{@code database}（数据库热更新覆盖）或 {@code default}（application.yml 默认值） */
    private String source;

    /** 内置主流 OpenAI 兼容服务商快捷预设列表 */
    private List<AiModelPreset> presets;
}
