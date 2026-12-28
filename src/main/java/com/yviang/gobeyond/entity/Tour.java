package com.yviang.gobeyond.entity;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 旅游产品实体类
 */
@Data
public class Tour {

    /** 主键ID */
    private Long id;

    /** 目的地ID，关联destination表 */
    private Long destinationId;

    /** 产品标题 */
    private String title;

    /** 产品副标题 */
    private String subtitle;

    /** 产品详细描述 */
    private String description;

    /** 售价 */
    private BigDecimal price;

    /** 原价 */
    private BigDecimal originalPrice;

    /** 产品主图URL */
    private String image;

    /** 产品图片列表，JSON格式 */
    private String images;

    /** 行程时长描述，如"3天2晚" */
    private String duration;

    /** 行程天数 */
    private Integer durationDays;

    /** 团型描述，如"2-12人小团" */
    private String groupSize;

    /** 最少成团人数 */
    private Integer minGroupSize;

    /** 最大参团人数 */
    private Integer maxGroupSize;

    /** 评分，0-5分 */
    private BigDecimal rating;

    /** 评价数量 */
    private Integer reviewCount;

    /** 产品亮点，JSON格式 */
    private String highlights;

    /** 费用包含，JSON格式 */
    private String includes;

    /** 费用不含，JSON格式 */
    private String excludes;

    /** 预订须知/注意事项，JSON格式 */
    private String notes;

    /** 预订信息说明，JSON格式 */
    private String bookingInfo;

    /** 退款政策 */
    private String refundPolicy;

    /** 排序值，数值越小越靠前 */
    private Integer sortOrder;

    /** 状态：0-下架，1-上架 */
    private Integer status;

    /** 游览次数 */
    private Integer viewCount;

    /** 预订次数 */
    private Integer bookingCount;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /** 是否删除：0-否，1-是 */
    private Integer isDeleted;

    /** 所属目的地名称（非数据库字段，查询装配） */
    private String destinationName;

    /** 关联行程列表（非数据库字段，详情装配） */
    private List<Itinerary> itineraries;

    /** 关联标签列表（非数据库字段，查询装配） */
    private List<Tag> tags;

    /** 个性化推荐理由（非数据库字段，推荐引擎排序时按需装配） */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String recommendReason;

    /** 推荐命中标签（非数据库字段，推荐引擎排序时按需装配） */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<String> matchTags;
}
