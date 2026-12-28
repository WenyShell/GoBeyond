package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Tag;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 目的地Mapper接口
 */
@Mapper
public interface DestinationMapper {

    /**
     * 根据ID查询目的地
     */
    Destination selectById(Long id);

    /**
     * 批量按 ID 查询未删除目的地，消除收藏/列表场景下的 N+1 查询。
     */
    List<Destination> selectByIds(@Param("ids") List<Long> ids);

    /**
     * 查询所有上架的目的地
     */
    List<Destination> selectAllActive();

    /**
     * 根据省份查询目的地
     */
    List<Destination> selectByProvince(@Param("province") String province);

    /**
     * 根据城市查询目的地
     */
    List<Destination> selectByCity(@Param("city") String city);

    /**
     * 搜索目的地
     */
    List<Destination> search(@Param("keyword") String keyword);

    /**
     * 查询热门目的地
     */
    List<Destination> selectHotDestinations(@Param("limit") int limit);

    /**
     * 插入目的地
     */
    int insert(Destination destination);

    /**
     * 更新目的地
     */
    int update(Destination destination);

    /**
     * 根据ID删除目的地
     */
    int deleteById(Long id);

/**
 * 增加浏览次数
 */
int incrementViewCount(Long id);

/**
 * 查询目的地的标签
 */
List<Tag> selectDestinationTags(@Param("destinationId") Long destinationId);
}
