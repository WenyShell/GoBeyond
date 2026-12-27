package com.yviang.gobeyond.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * 对话请求体
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AiChatRequest {

    private String sessionId;
    private String message;
}
