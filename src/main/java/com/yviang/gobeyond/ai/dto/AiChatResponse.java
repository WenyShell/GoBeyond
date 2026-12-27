package com.yviang.gobeyond.ai.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * AI 对话响应体
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatResponse {

    private String sessionId;
    private String reply;
    private String mode;
    private String model;
    private List<String> toolSteps;
    private List<AiCard> cards;
    private List<String> followUps;
    private Map<String, Object> pageLink;
}
