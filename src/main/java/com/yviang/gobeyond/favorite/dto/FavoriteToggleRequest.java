package com.yviang.gobeyond.favorite.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * 收藏切换请求 DTO（{@code POST /api/favorites/toggle}）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class FavoriteToggleRequest {

    /** 收藏目标类型：{@code tour} 或 {@code destination} */
    private String targetType;

    /** 收藏目标ID */
    private Long targetId;
}
