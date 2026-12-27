package com.yviang.gobeyond.service;

import com.yviang.gobeyond.dto.OrderCreateRequest;
import com.yviang.gobeyond.entity.Order;

import java.util.List;

/**
 * 订单服务接口
 *
 * 订单状态枚举：
 * 0 - 待付款
 * 1 - 已付款
 * 2 - 已确认
 * 3 - 已完成
 * 4 - 已取消
 * 5 - 已退款
 */
public interface OrderService {

    /**
     * 创建订单（服务端校验线路与参数并重算金额）
     */
    Order createOrder(OrderCreateRequest request, Long userId);

    /**
     * 获取当前用户订单列表（可选按状态筛选）
     */
    List<Order> getOrdersByUserId(Long userId, Integer status);

    /**
     * 获取当前用户订单详情（校验本人归属）
     */
    Order getOrderDetailForUser(Long orderId, Long userId);

    /**
     * 模拟支付订单（仅待付款 status=0 允许流转为已付款 status=1）
     */
    Order payOrder(Long orderId, Long userId, String payMethod);

    /**
     * 取消订单（仅待付款 status=0 或已付款 status=1 允许流转为已取消 status=4）
     */
    Order cancelOrder(Long orderId, Long userId, String cancelReason);
}
