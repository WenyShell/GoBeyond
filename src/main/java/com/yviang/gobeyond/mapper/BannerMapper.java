package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.Banner;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 轮播图Mapper接口
 */
@Mapper
public interface BannerMapper {

    /**
     * 根据ID查询轮播图
     */
    Banner selectById(Long id);

    /**
     * 查询所有启用的轮播图
     */
    List<Banner> selectAllActive();

    /**
     * 查询当前有效的轮播图
     */
    List<Banner> selectValidBanners(@Param("now") LocalDateTime now);

    /**
     * 根据链接类型查询
     */
    List<Banner> selectByLinkType(@Param("linkType") String linkType);

    /**
     * 插入轮播图
     */
    int insert(Banner banner);

    /**
     * 更新轮播图
     */
    int update(Banner banner);

    /**
     * 根据ID删除轮播图
     */
    int deleteById(Long id);
}
