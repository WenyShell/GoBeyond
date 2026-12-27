package com.yviang.gobeyond.controller;

import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.dto.OrderCreateRequest;
import com.yviang.gobeyond.entity.Order;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.UnauthorizedException;
import com.yviang.gobeyond.service.OrderService;
import com.yviang.gobeyond.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 订单控制器
 */
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
@CrossOrigin
public class OrderController {

    private final OrderService orderService;
    private final UserService userService;

    /**
     * 创建订单
     */
    @PostMapping
    public Result<Order> createOrder(@RequestBody OrderCreateRequest request) {
        Long userId = requireCurrentUserId();
        Order createdOrder = orderService.createOrder(request, userId);
        return Result.success(createdOrder);
    }

    /**
     * 获取当前登录用户的订单列表（兼容 GET /api/orders 与 GET /api/orders/mine）
     */
    @GetMapping({"", "/mine"})
    public Result<List<Order>> getMyOrders(@RequestParam(required = false) Integer status) {
        Long userId = requireCurrentUserId();
        List<Order> orders = orderService.getOrdersByUserId(userId, status);
        return Result.success(orders);
    }

    /**
     * 获取订单详情（强校验本人归属）
     */
    @GetMapping("/{id}")
    public Result<Order> getOrderDetail(@PathVariable Long id) {
        Long userId = requireCurrentUserId();
        Order order = orderService.getOrderDetailForUser(id, userId);
        return Result.success(order);
    }

    /**
     * 模拟支付订单（仅待付款 status=0 -> 已付款 status=1）
     */
    @PostMapping("/{id}/pay")
    public Result<Order> payOrder(@PathVariable Long id,
                                  @RequestBody(required = false) Map<String, String> body) {
        Long userId = requireCurrentUserId();
        String payMethod = (body != null) ? body.get("payMethod") : null;
        Order paidOrder = orderService.payOrder(id, userId, payMethod);
        return Result.success(paidOrder);
    }

    /**
     * 取消订单（同时兼容 POST 与 PUT，仅待付款 0 或已付款 1 -> 已取消 4）
     */
    @RequestMapping(value = "/{id}/cancel", method = {RequestMethod.POST, RequestMethod.PUT})
    public Result<Order> cancelOrder(@PathVariable Long id,
                                     @RequestBody(required = false) Map<String, String> body) {
        Long userId = requireCurrentUserId();
        String cancelReason = (body != null) ? body.get("cancelReason") : null;
        Order canceledOrder = orderService.cancelOrder(id, userId, cancelReason);
        return Result.success(canceledOrder);
    }

    private Long requireCurrentUserId() {
        User user = userService.getCurrentUser();
        if (user == null || user.getId() == null) {
            throw new UnauthorizedException("请先登录");
        }
        return user.getId();
    }
}
