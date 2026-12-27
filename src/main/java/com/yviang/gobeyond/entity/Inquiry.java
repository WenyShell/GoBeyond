package com.yviang.gobeyond.entity;

import lombok.Data;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 咨询实体类
 */
@Data
public class Inquiry {

    /** 主键ID */
    private Long id;

    /** 咨询编号 */
    private String inquiryNo;

    /** 用户ID，关联user表 */
    private Long userId;

    /** 咨询人姓名 */
    private String name;

    /** 咨询人电话 */
    private String phone;

    /** 咨询人邮箱 */
    private String email;

    /** 咨询类型：product-产品咨询，custom-行程定制，service-售后服务，complaint-投诉建议，other-其他 */
    private String type;

    /** 意向目的地 */
    private String destination;

    /** 计划出行日期 */
    private LocalDate travelDate;

    /** 出行人数 */
    private Integer peopleCount;

    /** 预算范围 */
    private String budget;

    /** 咨询内容 */
    private String content;

    /** 处理状态：0-待处理，1-处理中，2-已回复，3-已关闭 */
    private Integer status;

    /** 回复内容 */
    private String replyContent;

    /** 回复时间 */
    private LocalDateTime replyTime;

    /** 回复人ID，关联user表 */
    private Long repliedBy;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
