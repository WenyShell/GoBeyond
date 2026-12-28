package com.yviang.gobeyond.recommend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * 用户旅行画像摘要视图对象，供前端偏好中心、推荐条头部及 AI 助理读取用户画像状态。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserProfileSummaryVO {

    /** 画像冷启动档位：{@code cold}（纯冷启动）/ {@code light}（轻度冷启动）/ {@code active}（活跃用户） */
    private String mode;

    /** 画像权重最高的偏好标签列表 */
    @Builder.Default
    private List<String> topTags = Collections.emptyList();

    /** 推断或显式设置的预算档位：{@code all} / {@code budget} / {@code comfort} / {@code luxury} */
    private String budgetLevel;

    /** 推断或显式设置的行程天数档位：{@code all} / {@code short} / {@code medium} / {@code long} */
    private String daysRange;

    /** 有效正向交互计数（融合行为日志、收藏、有效订单与咨询） */
    private int behaviorCount;

    /** 是否已配置显式旅行偏好 */
    private boolean hasExplicitPreferences;
}
