package com.yviang.gobeyond.favorite.controller;

import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.favorite.FavoriteService;
import com.yviang.gobeyond.favorite.dto.FavoriteListResponse;
import com.yviang.gobeyond.favorite.dto.FavoriteSyncRequest;
import com.yviang.gobeyond.favorite.dto.FavoriteToggleRequest;
import com.yviang.gobeyond.favorite.dto.FavoriteToggleResponse;
import com.yviang.gobeyond.interceptor.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 用户收藏 REST 控制器。
 *
 * <p><b>鉴权语义</b>：全部接口均受 {@code AuthInterceptor} 严格鉴权保护（未登录返回 401），
 * 用户归属严格取自 {@code UserContext.getCurrentUserId()}。</p>
 */
@RestController
@RequestMapping("/api/favorites")
@RequiredArgsConstructor
@CrossOrigin
public class FavoriteController {

    private final FavoriteService favoriteService;

    /**
     * 获取当前登录用户的收藏列表（支持可选 {@code targetType=tour|destination} 筛选）。
     *
     * @param targetType 可选分类过滤
     * @return 收藏全量视图（{@code tours/destinations/tourIds/destinationIds}）
     */
    @GetMapping
    public Result<FavoriteListResponse> list(@RequestParam(required = false) String targetType) {
        return Result.success(favoriteService.getFavorites(UserContext.getCurrentUserId(), targetType));
    }

    /**
     * 切换指定线路或目的地的收藏状态，并同步记录行为日志。
     *
     * @param request 切换请求体
     * @return 切换后的状态与最新收藏数
     */
    @PostMapping("/toggle")
    public Result<FavoriteToggleResponse> toggle(@RequestBody(required = false) FavoriteToggleRequest request) {
        return Result.success(favoriteService.toggleFavorite(UserContext.getCurrentUserId(), request));
    }

    /**
     * 幂等同步前端离线收藏至当前登录账号，并返回合并后的最新收藏全量数据。
     *
     * @param request 同步请求体
     * @return 最新全量收藏数据
     */
    @PostMapping("/sync")
    public Result<FavoriteListResponse> sync(@RequestBody(required = false) FavoriteSyncRequest request) {
        return Result.success(favoriteService.syncFavorites(UserContext.getCurrentUserId(), request));
    }
}
