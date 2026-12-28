package com.yviang.gobeyond.favorite.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 本地离线收藏同步项 DTO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class FavoriteSyncItem {

    /** 收藏目标类型：{@code tour} 或 {@code destination} */
    private String targetType;

    /** 收藏目标ID */
    private Long targetId;
}
