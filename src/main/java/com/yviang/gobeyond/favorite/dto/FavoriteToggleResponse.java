package com.yviang.gobeyond.favorite.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 收藏切换响应视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FavoriteToggleResponse {

    /** 切换后的最新收藏状态：{@code true} 表示已收藏，{@code false} 表示已取消 */
    private boolean favorited;

    /** 当前用户最新有效收藏总数 */
    private int count;
}
