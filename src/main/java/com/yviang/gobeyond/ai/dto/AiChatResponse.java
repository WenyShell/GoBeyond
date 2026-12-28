package com.yviang.gobeyond.ai.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * AI 对话统一响应体（同步接口直接返回，SSE 流式接口作为 {@code done} 事件的数据载荷下发）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatResponse {

    /** 本次对话所属的会话标识（供前端后续轮次透传） */
    private String sessionId;

    /** 助理生成的 Markdown 正文回复（不含原始 HTML 标签或未清洗 JSON） */
    private String reply;

    /** 执行引擎模式：{@code spring-ai}（外部大模型工具调用）或 {@code local-fallback}（本地数据库智能引擎） */
    private String mode;

    /** 实际响应的模型名称（如 {@code deepseek-chat}、{@code qwen-plus} 或 {@code local-db-engine}） */
    private String model;

    /** 本轮工具执行轨迹列表，按调用顺序记录，用于前端展示思考/查询步骤 */
    private List<String> toolSteps;

    /** 本轮产出的结构化交互卡片集合（详见 {@link AiCard} 载荷契约） */
    private List<AiCard> cards;

    /** 下一步快捷追问建议列表（通常返回 3 条与当前卡片和用户状态契合的务实追问） */
    private List<String> followUps;

    /** 站内直达链接对象（可选，包含 {@code label}、{@code path} 与 {@code query} 三个键，由前端白名单校验后跳转） */
    private Map<String, Object> pageLink;
}
