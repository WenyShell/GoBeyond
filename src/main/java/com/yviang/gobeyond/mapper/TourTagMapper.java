package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.TourTag;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 产品标签关联Mapper接口
 */
@Mapper
public interface TourTagMapper {

    /**
     * 插入关联
     */
    int insert(TourTag tourTag);

    /**
     * 批量插入关联
     */
    int batchInsert(@Param("list") List<TourTag> list);

    /**
     * 根据产品ID删除所有关联
     */
    int deleteByTourId(Long tourId);

    /**
     * 根据标签ID删除所有关联
     */
    int deleteByTagId(Long tagId);

    /**
     * 根据产品ID和标签ID删除关联
     */
    int deleteByTourIdAndTagId(@Param("tourId") Long tourId, @Param("tagId") Long tagId);
}
