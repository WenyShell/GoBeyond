package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.Order;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单Mapper接口
 */
@Mapper
public interface OrderMapper {

    /**
     * 根据ID查询订单
     */
    Order selectById(Long id);

    /**
     * 根据订单号查询订单
     */
    Order selectByOrderNo(String orderNo);

    /**
     * 根据用户ID查询订单列表
     */
    List<Order> selectByUserId(@Param("userId") Long userId);

    /**
     * 根据用户ID和状态查询订单
     */
    List<Order> selectByUserIdAndStatus(@Param("userId") Long userId, @Param("status") Integer status);

    /**
     * 根据产品ID查询订单
     */
    List<Order> selectByTourId(@Param("tourId") Long tourId);

    /**
     * 查询待处理订单
     */
    List<Order> selectPendingOrders();

    /**
     * 插入订单
     */
    int insert(Order order);

    /**
     * 更新订单
     */
    int update(Order order);

    /**
     * 更新订单状态
     */
    int updateStatus(@Param("id") Long id, @Param("status") Integer status);

    /**
     * 原子支付订单（仅待付款 status=0 可流转为已付款 status=1）
     */
    int payOrderAtomically(@Param("id") Long id,
                           @Param("userId") Long userId,
                           @Param("payTime") LocalDateTime payTime,
                           @Param("payMethod") String payMethod,
                           @Param("payTradeNo") String payTradeNo);

    /**
     * 原子取消订单（仅待付款 status=0 或已付款 status=1 可流转为已取消 status=4）
     */
    int cancelOrderAtomically(@Param("id") Long id,
                              @Param("userId") Long userId,
                              @Param("cancelTime") LocalDateTime cancelTime,
                              @Param("cancelReason") String cancelReason);

    /**
     * 根据ID删除订单
     */
    int deleteById(Long id);

    /**
     * 查询有效订单集合（仅 {@code status IN (1, 2, 3)}，排除已取消与已退款），供推荐引擎构建画像与协同过滤矩阵。
     *
     * @return 有效订单列表
     */
    List<Order> selectValidOrdersForRecommendation();
}
