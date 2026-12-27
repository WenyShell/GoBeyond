package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.Tag;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 标签Mapper接口
 */
@Mapper
public interface TagMapper {

    /**
     * 根据ID查询标签
     */
    Tag selectById(Long id);

    /**
     * 根据类型查询标签
     */
    List<Tag> selectByType(@Param("type") String type);

    /**
     * 根据名称和类型查询标签
     */
    Tag selectByNameAndType(@Param("name") String name, @Param("type") String type);

    /**
     * 查询所有目的地标签
     */
    List<Tag> selectDestinationTags();

/**
 * 查询所有产品标签
 */
List<Tag> selectTourTags();

/**
 * 查询所有标签
 */
List<Tag> selectAllTags();

/**
 * 根据目的地ID查询标签
 */
    List<Tag> selectByDestinationId(@Param("destinationId") Long destinationId);

    /**
     * 根据产品ID查询标签
     */
    List<Tag> selectByTourId(@Param("tourId") Long tourId);

    /**
     * 插入标签
     */
    int insert(Tag tag);

    /**
     * 更新标签
     */
    int update(Tag tag);

    /**
     * 根据ID删除标签
     */
    int deleteById(Long id);
}
