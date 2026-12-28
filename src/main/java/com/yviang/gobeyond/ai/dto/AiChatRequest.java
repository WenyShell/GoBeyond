package com.yviang.gobeyond.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * AI 多轮对话请求体，供同步对话（{@code POST /api/ai/chat}）与 SSE 流式对话（{@code POST /api/ai/chat/stream}）共用。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AiChatRequest {

    /** 会话唯一标识（可为空；为空时服务端自动生成 UUID 并在响应中回传，用于关联滑窗记忆） */
    private String sessionId;

    /** 本轮用户输入的自然语言消息（必填，不能为空白串） */
    private String message;
}
