package com.yviang.gobeyond.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 轮播图实体类
 */
@Data
public class Banner {

    /** 主键ID */
    private Long id;

    /** 轮播图标题 */
    private String title;

    /** 轮播图副标题 */
    private String subtitle;

    /** 轮播图图片URL */
    private String image;

    /** 链接类型：tour-产品页，destination-目的地页，custom-定制页，url-外部链接，none-无链接 */
    private String linkType;

    /** 链接ID（产品ID或目的地ID） */
    private Long linkId;

    /** 链接URL（外部链接时使用） */
    private String linkUrl;

    /** 按钮文字 */
    private String buttonText;

    /** 排序值 */
    private Integer sortOrder;

    /** 状态：0-禁用，1-启用 */
    private Integer status;

    /** 展示开始时间 */
    private LocalDateTime startTime;

    /** 展示结束时间 */
    private LocalDateTime endTime;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
