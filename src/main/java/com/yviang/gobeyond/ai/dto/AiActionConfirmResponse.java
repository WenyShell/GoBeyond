package com.yviang.gobeyond.ai.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 两步确认写操作（确认生单 / 确认提交咨询）统一回执响应体。
 *
 * <p>仅在用户显式点击草稿卡片确认按钮并完成登录鉴权、服务端校验与数据库落库后返回。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiActionConfirmResponse {

    /** 面向用户的自然语言回执说明（包含真实单号、线路标题或联系电话等关键信息） */
    private String reply;

    /** 落库回执结构化卡片（{@code type=order_receipt} 或 {@code type=inquiry_receipt}） */
    private AiCard card;
}
