package com.yviang.gobeyond.entity;

import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 订单实体类
 */
@Data
public class Order {

    /** 主键ID */
    private Long id;

    /** 订单号 */
    private String orderNo;

    /** 设置订单号 */
    public void setOrderNumber(String orderNumber) {
        this.orderNo = orderNumber;
    }

    /** 用户ID，关联user表 */
    private Long userId;

    /** 产品ID，关联tour表 */
    private Long tourId;

    /** 产品标题 */
    private String tourTitle;

    /** 产品图片URL */
    private String tourImage;

    /** 出发日期 */
    private LocalDate departureDate;

    /** 返回日期 */
    private LocalDate returnDate;

    /** 行程时长描述 */
    private String duration;

    /** 成人数量 */
    private Integer adultCount;

    /** 儿童数量 */
    private Integer childCount;

    /** 成人单价 */
    private BigDecimal adultPrice;

    /** 儿童单价 */
    private BigDecimal childPrice;

    /** 订单总金额 */
    private BigDecimal totalAmount;

    /** 优惠金额 */
    private BigDecimal discountAmount;

    /** 应付金额 */
    private BigDecimal payableAmount;

    /** 已付金额 */
    private BigDecimal paidAmount;

    /** 联系人姓名 */
    private String contactName;

    /** 联系人电话 */
    private String contactPhone;

    /** 联系人邮箱 */
    private String contactEmail;

    /** 联系人微信 */
    private String contactWechat;

    /** 订单备注 */
    private String remark;

    /** 订单状态：0-待付款，1-已付款，2-已确认，3-已完成，4-已取消，5-已退款 */
    private Integer status;

    /** 支付状态：0-未支付，1-已支付 */
    private Integer payStatus;

    /** 支付时间 */
    private LocalDateTime payTime;

    /** 支付方式：alipay-支付宝，wechat-微信 */
    private String payMethod;

    /** 支付交易号 */
    private String payTradeNo;

    /** 确认时间 */
    private LocalDateTime confirmTime;

    /** 取消时间 */
    private LocalDateTime cancelTime;

    /** 取消原因 */
    private String cancelReason;

    /** 完成时间 */
    private LocalDateTime finishTime;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
