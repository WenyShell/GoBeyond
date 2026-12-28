package com.yviang.gobeyond.recommend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * 个性化线路推荐接口统一响应对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersonalizedRecommendationResponse {

    /** 生效推荐策略：{@code cold_start} / {@code session_hybrid} / {@code light_hybrid} / {@code active_hybrid} */
    private String strategy;

    /** 是否已进入个性化推荐模式（纯冷启动兜底时为 {@code false}） */
    @JsonProperty("isPersonalized")
    private boolean isPersonalized;

    /** 推荐栏副标题文案（自然编辑部口吻） */
    private String subtitle;

    /** 当前用户/访客的画像摘要 */
    private UserProfileSummaryVO profileSummary;

    /** 重排后的推荐线路列表 */
    @Builder.Default
    private List<RecommendedTourVO> items = Collections.emptyList();
}
