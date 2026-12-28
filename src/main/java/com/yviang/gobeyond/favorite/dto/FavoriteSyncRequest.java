package com.yviang.gobeyond.favorite.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.Collections;
import java.util.List;

/**
 * 登录后离线收藏批量幂等同步请求 DTO（{@code POST /api/favorites/sync}）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class FavoriteSyncRequest {

    /** 待合并的本地收藏条目列表 */
    private List<FavoriteSyncItem> items = Collections.emptyList();
}
