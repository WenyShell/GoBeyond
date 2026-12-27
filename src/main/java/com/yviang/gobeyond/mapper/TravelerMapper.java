package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.Traveler;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 出游人Mapper接口
 */
@Mapper
public interface TravelerMapper {

    /**
     * 根据ID查询出游人
     */
    Traveler selectById(Long id);

    /**
     * 根据订单ID查询出游人列表
     */
    List<Traveler> selectByOrderId(@Param("orderId") Long orderId);

    /**
     * 插入出游人
     */
    int insert(Traveler traveler);

    /**
     * 批量插入出游人
     */
    int batchInsert(@Param("list") List<Traveler> list);

    /**
     * 更新出游人
     */
    int update(Traveler traveler);

    /**
     * 根据ID删除出游人
     */
    int deleteById(Long id);

    /**
     * 根据订单ID删除所有出游人
     */
    int deleteByOrderId(Long orderId);
}
