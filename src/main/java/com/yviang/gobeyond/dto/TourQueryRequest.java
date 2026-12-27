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
