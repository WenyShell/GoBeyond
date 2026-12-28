package com.yviang.gobeyond.recommend.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 用户显式旅行偏好 DTO，与 {@code user.preferences} JSON 列一一对应。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class UserTravelPreferencesDTO {

    /** 偏爱主题/目的地标签（最多 3 项） */
    private List<String> preferredTags = new ArrayList<>();

    /** 预算档位：{@code all} / {@code budget} / {@code comfort} / {@code luxury} */
    private String budgetLevel = "all";

    /** 行程天数偏好：{@code all} / {@code short} / {@code medium} / {@code long} */
    private String daysRange = "all";

    /** 出行玩法风格（最多 3 项，如纯玩团、亲子游、户外轻徒步） */
    private List<String> travelStyles = new ArrayList<>();

    /** 偏好出行季节（如 {@code spring/summer/autumn/winter} 或中文季节） */
    private List<String> preferredSeasons = new ArrayList<>();

    /** 最近一次更新时间戳（ISO-8601 字符串） */
    private String updatedAt;

    /**
     * 判断当前偏好对象是否实质为空（用于支持用户清空偏好或识别是否配置过显式偏好）。
     *
     * @return 若所有有效偏好项均为空或默认值则返回 {@code true}
     */
    public boolean isEffectivelyEmpty() {
        boolean noTags = preferredTags == null || preferredTags.isEmpty();
        boolean noStyles = travelStyles == null || travelStyles.isEmpty();
        boolean noSeasons = preferredSeasons == null || preferredSeasons.isEmpty();
        boolean defaultBudget = budgetLevel == null || budgetLevel.isBlank() || "all".equalsIgnoreCase(budgetLevel);
        boolean defaultDays = daysRange == null || daysRange.isBlank() || "all".equalsIgnoreCase(daysRange);
        return noTags && noStyles && noSeasons && defaultBudget && defaultDays;
    }
}
