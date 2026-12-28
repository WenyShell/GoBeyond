package com.yviang.gobeyond.ai.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 开箱可用的外部大模型服务商预设项（供前端配置弹窗一键填充 Base URL 与默认模型）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiModelPreset {

    /** 预设展示名称（如 {@code DeepSeek}、{@code 通义千问 DashScope}） */
    private String name;

    /** 服务商唯一编码（如 {@code deepseek}、{@code dashscope}） */
    private String provider;

    /** 该服务商标准的 OpenAI 兼容协议 Base URL */
    private String baseUrl;

    /** 推荐默认对话模型名称 */
    private String model;
}
