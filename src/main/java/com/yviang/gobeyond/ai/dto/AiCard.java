package com.yviang.gobeyond.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * AI 对话结构化交互卡片（与前端约定严格对齐）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AiCard {

    private String type;
    private String title;
    private List<Map<String, Object>> items;
    private Map<String, Object> payload;
    private List<Map<String, Object>> orders;
    private List<Map<String, Object>> inquiries;
    private String message;
    private String redirect;
}
