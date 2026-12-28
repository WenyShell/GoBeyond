package com.yviang.gobeyond.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 旅游线路多维查询条件
 */
@Data
public class TourQueryRequest {
    private String keyword;
    private Long destinationId;
    private Long tagId;
    private BigDecimal minPrice;
    private BigDecimal maxPrice;
    private Integer minDays;
    private Integer maxDays;
    private String sort;
    private Integer page = 1;
    private Integer size = 12;
    /** 当前登录用户ID（仅在 sort=match 个性化排序时由服务端注入，非 SQL 条件） */
    private Long userId;
    /** 匿名访客标识（来源于 X-Visitor-Id 请求头，仅在 sort=match 时使用） */
    private String visitorId;
    /** 可选会话偏好标签（仅在 sort=match 时用于游客即时 CB 融合排序） */
    private java.util.List<String> tags;
    /** 可选预算档位（仅在 sort=match 时使用） */
    private String budgetLevel;
    /** 可选行程天数档位（仅在 sort=match 时使用） */
    private String daysRange;
    /** 可选出行玩法风格（仅在 sort=match 时使用） */
    private java.util.List<String> travelStyles;

    public int getOffset() {
        int safePage = (page == null || page < 1) ? 1 : page;
        int safeSize = getSafeSize();
        return (safePage - 1) * safeSize;
    }

    public int getSafePage() {
        return (page == null || page < 1) ? 1 : page;
    }

    public int getSafeSize() {
        if (size == null || size < 1) {
            return 12;
        }
        return Math.min(size, 100);
    }
}
