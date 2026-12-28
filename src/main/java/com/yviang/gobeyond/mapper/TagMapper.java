package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.EntityTag;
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
     * 批量按产品ID集合查询标签映射，消除列表/推荐特征加载场景下的 N+1 查询。
     *
     * @param tourIds 产品ID集合
     * @return 带 {@code targetId} 的标签关联投影列表
     */
    List<EntityTag> selectByTourIds(@Param("tourIds") List<Long> tourIds);

    /**
     * 批量按目的地ID集合查询标签映射，消除推荐特征加载场景下的 N+1 查询。
     *
     * @param destinationIds 目的地ID集合
     * @return 带 {@code targetId} 的标签关联投影列表
     */
    List<EntityTag> selectByDestinationIds(@Param("destinationIds") List<Long> destinationIds);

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
