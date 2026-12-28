package com.yviang.gobeyond.favorite;

import com.yviang.gobeyond.favorite.dto.FavoriteListResponse;
import com.yviang.gobeyond.favorite.dto.FavoriteSyncRequest;
import com.yviang.gobeyond.favorite.dto.FavoriteToggleRequest;
import com.yviang.gobeyond.favorite.dto.FavoriteToggleResponse;

/**
 * 用户收藏领域服务接口。
 *
 * <p>提供收藏查询、切换收藏（自动联动行为日志与推荐缓存脏刷新）以及本地收藏幂等同步能力。</p>
 */
public interface FavoriteService {

    /**
     * 获取指定用户的收藏列表（可按 {@code tour} / {@code destination} 过滤）。
     *
     * @param userId     当前登录用户ID
     * @param targetType 可选分类过滤（为 {@code null} 或空时返回全部分类）
     * @return 收藏全量视图（包含实体列表与 ID 列表）
     */
    FavoriteListResponse getFavorites(Long userId, String targetType);

    /**
     * 切换指定目标的收藏状态，自动写入 {@code favorite}/{@code unfavorite} 行为日志并刷新推荐缓存。
     *
     * @param userId  当前登录用户ID
     * @param request 切换请求（{@code targetType}, {@code targetId}）
     * @return 最新收藏状态与用户当前收藏总数
     */
    FavoriteToggleResponse toggleFavorite(Long userId, FavoriteToggleRequest request);

    /**
     * 将前端离线缓存的收藏项通过 {@code INSERT IGNORE} 幂等合并至数据库，并返回最新全量收藏。
     *
     * @param userId  当前登录用户ID
     * @param request 同步请求体
     * @return 合并后的最新全量收藏列表
     */
    FavoriteListResponse syncFavorites(Long userId, FavoriteSyncRequest request);
}
