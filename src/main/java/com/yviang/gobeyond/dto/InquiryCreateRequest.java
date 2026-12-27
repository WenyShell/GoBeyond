package com.yviang.gobeyond.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 提交咨询请求 DTO（严格白名单字段，屏蔽 id/userId/status/replyContent 等服务端控制字段）
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class InquiryCreateRequest {

    /** 咨询人姓名（必填，trim 后非空，最长 50 字符） */
    private String name;

    /** 联系电话（必填，trim 后最长 20 字符，允许开头可选 +、数字、空格、()、-，数字总数 7-15） */
    private String phone;

    /** 咨询类型（必填，白名单: product/custom/service/complaint/other） */
    private String type;

    /** 咨询内容（必填，trim 后非空，连同可选来源前缀与换行符在内总长 <= 2000） */
    private String content;

    /** 邮箱（可选，非空时校验邮箱格式且最长 100 字符） */
    private String email;

    /** 意向目的地（可选，trim 后最长 100 字符） */
    private String destination;

    /** 计划出行日期（可选，ISO YYYY-MM-DD，空串视为 null） */
    private String travelDate;

    /** 出行人数（可选，1-99，缺省或 null 时默认 1） */
    @JsonDeserialize(using = StrictNumberDeserializers.StrictIntegerDeserializer.class)
    private Integer peopleCount;

    /** 预算范围（可选，trim 后最长 50 字符） */
    private String budget;

    /** 来源上下文（可选，与 sourceId 成对出现，仅允许 tour_detail / destination_detail） */
    private String source;

    /** 来源关联ID（可选，与 source 成对出现，必须为正整数 > 0） */
    @JsonDeserialize(using = StrictNumberDeserializers.StrictLongDeserializer.class)
    private Long sourceId;
}
