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
     * 获取精选产品
     */
    List<Tour> getFeaturedTours(int limit);

    /**
     * 获取旅游产品行程
     */
    List<Itinerary> getTourItinerary(Long tourId);
}
