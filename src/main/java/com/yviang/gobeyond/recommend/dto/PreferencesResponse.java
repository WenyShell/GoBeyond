package com.yviang.gobeyond.recommend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户旅行偏好查询与更新响应对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PreferencesResponse {

    /** 当前持久化的显式旅行偏好 */
    private UserTravelPreferencesDTO preferences;

    /** 融合显式偏好与隐式行为后的最新画像摘要 */
    private UserProfileSummaryVO profileSummary;
}
