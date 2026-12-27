package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.DestinationTag;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 目的地标签关联Mapper接口
 */
@Mapper
public interface DestinationTagMapper {

    /**
     * 插入关联
     */
    int insert(DestinationTag destinationTag);

    /**
     * 批量插入关联
     */
    int batchInsert(@Param("list") List<DestinationTag> list);

    /**
     * 根据目的地ID删除所有关联
     */
    int deleteByDestinationId(Long destinationId);

    /**
     * 根据标签ID删除所有关联
     */
    int deleteByTagId(Long tagId);

    /**
     * 根据目的地ID和标签ID删除关联
     */
    int deleteByDestinationIdAndTagId(@Param("destinationId") Long destinationId, @Param("tagId") Long tagId);
}
