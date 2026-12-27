package com.yviang.gobeyond.ai.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 两步确认写操作（确认生单/确认提交咨询）统一回执响应体
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiActionConfirmResponse {

    private String reply;
    private AiCard card;
}
