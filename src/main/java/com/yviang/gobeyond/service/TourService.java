package com.yviang.gobeyond.service;

import com.yviang.gobeyond.dto.PageResult;
import com.yviang.gobeyond.dto.TourQueryRequest;
import com.yviang.gobeyond.entity.Itinerary;
import com.yviang.gobeyond.entity.Tour;

import java.util.List;

/**
 * 旅游产品服务接口
 */
public interface TourService {

    /**
     * 根据ID查询产品详情（含行程与标签）
     */
    Tour getById(Long id);

    /**
     * 获取所有上架的产品
     */
    List<Tour> getAllActive();

    /**
     * 多维条件分页查询上架产品
     */
    PageResult<Tour> queryTours(TourQueryRequest query);

    /**
     * 根据目的地ID查询产品
     */
    List<Tour> getByDestinationId(Long destinationId);

    /**
     * 搜索产品
     */
    List<Tour> search(String keyword);

    /**
     * 获取热门产品
     */
    List<Tour> getHotTours(int limit);

    /**
     * 获取推荐产品
     */
    List<Tour> getRecommendedTours(int limit);

    /**
     * 基于用户画像或匿名访客会话获取混合推荐线路（附带 {@code recommendReason} 与 {@code matchTags}）。
     *
     * @param limit     返回条数上限
     * @param userId    登录用户ID（匿名时为 {@code null}）
     * @param visitorId 匿名访客标识（可选）
     * @return 推荐线路列表
     */
    default List<Tour> getRecommendedTours(int limit, Long userId, String visitorId) {
        return getRecommendedTours(limit);
    }

    /**
     * 获取精选产品
     */
    List<Tour> getFeaturedTours(int limit);

    /**
     * 获取旅游产品行程
     */
    List<Itinerary> getTourItinerary(Long tourId);
}
