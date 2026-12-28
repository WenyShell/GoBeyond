package com.yviang.gobeyond.recommend.dto;

import lombok.Data;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * 个性化线路推荐查询参数（纯领域对象，不依赖 Servlet API，供 REST 控制器与 AI 工具共用）。
 */
@Data
public class RecommendQuery {

    /** 返回条数上限，默认 6，最大 20 */
    private Integer limit = 6;

    /** 调用场景：{@code home} / {@code tours} / {@code ai} */
    private String scene = "home";

    /** 目标出行月份（1-12），缺省时取当前自然月 */
    private Integer month;

    /** 需要排除的线路ID集合（常用于前端“换一组”） */
    private Set<Long> excludeIds = Collections.emptySet();

    /** 会话级偏好标签列表（用于游客或临时筛选场景触发会话级 CB 融合） */
    private List<String> tags = Collections.emptyList();

    /** 预算档位：{@code all} / {@code budget} / {@code comfort} / {@code luxury} */
    private String budgetLevel = "all";

    /** 行程天数档位：{@code all} / {@code short} / {@code medium} / {@code long} */
    private String daysRange = "all";

    /** 玩法/出行风格标签列表 */
    private List<String> travelStyles = Collections.emptyList();

    /** 是否排除已支付/已完成订单对应线路（默认 {@code false}，改为降权 0.35） */
    private Boolean excludeBooked = Boolean.FALSE;

    /**
     * 获取归一化后的返回条数，限制在 {@code [1, 20]} 范围内。
     *
     * @return 安全条数上限
     */
    public int getSafeLimit() {
        if (limit == null || limit < 1) {
            return 6;
        }
        return Math.min(limit, 20);
    }

    /**
     * 获取有效月份（1-12），非法或缺失时回退为当前系统月份。
     *
     * @return 1-12 之间的有效月份
     */
    public int getEffectiveMonth() {
        if (month != null && month >= 1 && month <= 12) {
            return month;
        }
        return LocalDate.now().getMonthValue();
    }

    /**
     * 判断本次查询是否携带了游客/会话级筛选偏好条件。
     *
     * @return 若存在有效标签、预算、天数或风格偏好则返回 {@code true}
     */
    public boolean hasSessionPreferenceFilters() {
        boolean hasTags = tags != null && tags.stream().anyMatch(t -> t != null && !t.isBlank());
        boolean hasStyles = travelStyles != null && travelStyles.stream().anyMatch(s -> s != null && !s.isBlank());
        boolean hasBudget = budgetLevel != null && !budgetLevel.isBlank() && !"all".equalsIgnoreCase(budgetLevel.trim());
        boolean hasDays = daysRange != null && !daysRange.isBlank() && !"all".equalsIgnoreCase(daysRange.trim());
        return hasTags || hasStyles || hasBudget || hasDays;
    }

    /**
     * 返回是否排除已购线路的布尔值（空安全）。
     *
     * @return {@code true} 表示直接排除已购线路
     */
    public boolean isExcludeBookedEnabled() {
        return Boolean.TRUE.equals(excludeBooked);
    }
}
