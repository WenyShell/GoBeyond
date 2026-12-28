package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.dto.TourQueryRequest;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.entity.Itinerary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.List;

/**
 * 旅游产品Mapper接口
 */
@Mapper
public interface TourMapper {

    /**
     * 根据ID查询产品
     */
    Tour selectById(Long id);

    /**
     * 批量按 ID 查询未删除产品，消除收藏/列表场景下的 N+1 查询。
     */
    List<Tour> selectByIds(@Param("ids") List<Long> ids);

    /**
     * 查询所有上架的产品
     */
    List<Tour> selectAllActive();

    /**
     * 根据目的地ID查询产品
     */
    List<Tour> selectByDestinationId(@Param("destinationId") Long destinationId);

    /**
     * 根据价格范围查询产品
     */
    List<Tour> selectByPriceRange(@Param("minPrice") BigDecimal minPrice, @Param("maxPrice") BigDecimal maxPrice);

    /**
     * 搜索产品
     */
    List<Tour> search(@Param("keyword") String keyword);

    /**
     * 查询热门产品
     */
    List<Tour> selectHotTours(@Param("limit") int limit);

/**
 * 查询推荐产品
 */
List<Tour> selectRecommendedTours(@Param("limit") int limit);

/**
 * 查询精选产品
 */
List<Tour> selectFeaturedTours(@Param("limit") int limit);

/**
 * 根据行程天数查询
 */
    List<Tour> selectByDurationDays(@Param("days") Integer days);

    /**
     * 插入产品
     */
    int insert(Tour tour);

    /**
     * 更新产品
     */
    int update(Tour tour);

    /**
     * 根据ID删除产品
     */
    int deleteById(Long id);

    /**
     * 增加浏览次数
     */
    int incrementViewCount(Long id);

/**
 * 增加预订次数
 */
int incrementBookingCount(Long id);

    /**
     * 查询旅游产品行程
     */
    List<Itinerary> selectTourItinerary(@Param("tourId") Long tourId);

    /**
     * 多维条件查询在售旅游产品
     */
    List<Tour> queryActiveTours(@Param("query") TourQueryRequest query);

    /**
     * 多维条件统计在售旅游产品总数
     */
    long countActiveTours(@Param("query") TourQueryRequest query);
}
