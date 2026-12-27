package com.yviang.gobeyond.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 行程实体类
 */
@Data
public class Itinerary {

    /** 主键ID */
    private Long id;

    /** 产品ID，关联tour表 */
    private Long tourId;

    /** 行程天数 */
    private Integer dayNumber;

    /** 每日行程标题 */
    private String title;

    /** 行程内容描述 */
    private String content;

    /** 用餐安排：早餐-午餐-晚餐 */
    private String meals;

    /** 住宿安排 */
    private String accommodation;

    /** 游览景点，JSON格式 */
    private String scenicSpots;

    /** 活动安排，JSON格式 */
    private String activities;

    /** 温馨提示 */
    private String tips;

    /** 图片列表，JSON格式 */
    private String images;

    /** 排序值 */
    private Integer sortOrder;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
