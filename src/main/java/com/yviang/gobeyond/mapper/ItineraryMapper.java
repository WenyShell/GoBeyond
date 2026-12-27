package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.Itinerary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 行程Mapper接口
 */
@Mapper
public interface ItineraryMapper {

    /**
     * 根据ID查询行程
     */
    Itinerary selectById(Long id);

    /**
     * 根据产品ID查询行程列表
     */
    List<Itinerary> selectByTourId(@Param("tourId") Long tourId);

    /**
     * 根据产品ID和天数查询行程
     */
    Itinerary selectByTourIdAndDayNumber(@Param("tourId") Long tourId, @Param("dayNumber") Integer dayNumber);

    /**
     * 插入行程
     */
    int insert(Itinerary itinerary);

    /**
     * 批量插入行程
     */
    int batchInsert(@Param("list") List<Itinerary> list);

    /**
     * 更新行程
     */
    int update(Itinerary itinerary);

    /**
     * 根据ID删除行程
     */
    int deleteById(Long id);

    /**
     * 根据产品ID删除所有行程
     */
    int deleteByTourId(Long tourId);
}
