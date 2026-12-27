package com.yviang.gobeyond.service.impl;

import com.yviang.gobeyond.dto.OrderCreateRequest;
import com.yviang.gobeyond.entity.Order;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.exception.BadRequestException;
import com.yviang.gobeyond.exception.ConflictException;
import com.yviang.gobeyond.exception.ForbiddenException;
import com.yviang.gobeyond.exception.NotFoundException;
import com.yviang.gobeyond.exception.UnauthorizedException;
import com.yviang.gobeyond.exception.WriteRejectedException;
import com.yviang.gobeyond.mapper.OrderMapper;
import com.yviang.gobeyond.mapper.TourMapper;
import com.yviang.gobeyond.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 订单服务实现类
 *
 * 订单状态枚举：
 * 0 - 待付款
 * 1 - 已付款
 * 2 - 已确认
 * 3 - 已完成
 * 4 - 已取消
 * 5 - 已退款
 */
@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

    public static final int STATUS_PENDING_PAYMENT = 0;
    public static final int STATUS_PAID = 1;
    public static final int STATUS_CONFIRMED = 2;
    public static final int STATUS_COMPLETED = 3;
    public static final int STATUS_CANCELLED = 4;
    public static final int STATUS_REFUNDED = 5;

    private static final BigDecimal CHILD_PRICE_RATE = new BigDecimal("0.50");
    private static final int MAX_PASSENGERS_PER_TYPE = 50;
    private static final int MAX_CONTACT_NAME_LENGTH = 50;
    private static final int MAX_CONTACT_PHONE_LENGTH = 20;
    private static final int MAX_REMARK_LENGTH = 500;
    private static final Set<String> ALLOWED_PAY_METHODS = Set.of("alipay", "wechat", "card", "mock");

    private static final Pattern ISO_DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^\\+?[0-9 ()\\-]+$");
    private static final DateTimeFormatter ORDER_NO_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");
    private static final char[] HEX_CHARS = "0123456789ABCDEF".toCharArray();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final OrderMapper orderMapper;
    private final TourMapper tourMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Order createOrder(OrderCreateRequest request, Long userId) {
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
        if (request == null) {
            throw new BadRequestException("请求体不能为空");
        }
        if (request.getTourId() == null || request.getTourId() <= 0) {
            throw new BadRequestException("请选择有效的旅游线路");
        }

        Tour tour = tourMapper.selectById(request.getTourId());
        if (tour == null) {
            throw new NotFoundException("旅游产品不存在");
        }
        if (!Integer.valueOf(1).equals(tour.getStatus())) {
            throw new BadRequestException("该旅游产品暂不可预订");
        }
        if (tour.getPrice() == null || tour.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("该旅游产品价格配置异常，暂不可预订");
        }

        LocalDate departureDate = parseAndValidateDepartureDate(request.getDepartureDate());
        int adultCount = validateAdultCount(request.getAdultCount());
        int childCount = validateChildCount(request.getChildCount());
        String contactName = validateContactName(request.getContactName());
        String contactPhone = validateContactPhone(request.getContactPhone());
        String contactEmail = trimToNull(request.getContactEmail());
        String contactWechat = trimToNull(request.getContactWechat());
        String remark = validateRemark(request.getRemark());

        // 服务端重新计算价格（绝不信任前端传入金额）：儿童价为成人价 50%
        BigDecimal adultPrice = tour.getPrice().setScale(2, RoundingMode.HALF_UP);
        BigDecimal childPrice = adultPrice.multiply(CHILD_PRICE_RATE).setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalAmount = adultPrice.multiply(BigDecimal.valueOf(adultCount))
                .add(childPrice.multiply(BigDecimal.valueOf(childCount)))
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal zero = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        LocalDate returnDate = (tour.getDurationDays() != null && tour.getDurationDays() > 1)
                ? departureDate.plusDays(tour.getDurationDays() - 1L)
                : departureDate;

        Order order = new Order();
        order.setOrderNo(generateOrderNo("GB"));
        order.setUserId(userId);
        order.setTourId(tour.getId());
        order.setTourTitle(tour.getTitle());
        order.setTourImage(tour.getImage());
        order.setDepartureDate(departureDate);
        order.setReturnDate(returnDate);
        order.setDuration(tour.getDuration());
        order.setAdultCount(adultCount);
        order.setChildCount(childCount);
        order.setAdultPrice(adultPrice);
        order.setChildPrice(childPrice);
        order.setTotalAmount(totalAmount);
        order.setDiscountAmount(zero);
        order.setPayableAmount(totalAmount);
        order.setPaidAmount(zero);
        order.setContactName(contactName);
        order.setContactPhone(contactPhone);
        order.setContactEmail(contactEmail);
        order.setContactWechat(contactWechat);
        order.setRemark(remark);
        order.setStatus(STATUS_PENDING_PAYMENT);
        order.setPayStatus(0);

        int inserted = orderMapper.insert(order);
        if (inserted <= 0 || order.getId() == null) {
            throw new WriteRejectedException("订单创建失败，请稍后重试");
        }
        tourMapper.incrementBookingCount(tour.getId());

        Order persisted = orderMapper.selectById(order.getId());
        return persisted != null ? persisted : order;
    }

    @Override
    public List<Order> getOrdersByUserId(Long userId, Integer status) {
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
        if (status != null) {
            return orderMapper.selectByUserIdAndStatus(userId, status);
        }
        return orderMapper.selectByUserId(userId);
    }

    @Override
    public Order getOrderDetailForUser(Long orderId, Long userId) {
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
        Order order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new NotFoundException("订单不存在");
        }
        if (!userId.equals(order.getUserId())) {
            throw new ForbiddenException("无权限查看该订单");
        }
        return order;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Order payOrder(Long orderId, Long userId, String payMethod) {
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
        Order order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new NotFoundException("订单不存在");
        }
        if (!userId.equals(order.getUserId())) {
            throw new ForbiddenException("无权限操作该订单");
        }
        if (!Integer.valueOf(STATUS_PENDING_PAYMENT).equals(order.getStatus())) {
            throw new ConflictException("当前订单状态不允许支付");
        }

        String normalizedMethod = trimToNull(payMethod);
        if (normalizedMethod == null) {
            normalizedMethod = "alipay";
        } else {
            normalizedMethod = normalizedMethod.toLowerCase();
            if (!ALLOWED_PAY_METHODS.contains(normalizedMethod)) {
                throw new BadRequestException("不支持的支付方式，仅支持 alipay/wechat/card/mock");
            }
        }

        LocalDateTime payTime = LocalDateTime.now();
        String tradeNo = generateOrderNo("PAY");
        int updated = orderMapper.payOrderAtomically(orderId, userId, payTime, normalizedMethod, tradeNo);
        if (updated <= 0) {
            throw new ConflictException("订单状态已变更，无法重复支付");
        }
        return orderMapper.selectById(orderId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Order cancelOrder(Long orderId, Long userId, String cancelReason) {
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
        Order order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new NotFoundException("订单不存在");
        }
        if (!userId.equals(order.getUserId())) {
            throw new ForbiddenException("无权限操作该订单");
        }
        Integer currentStatus = order.getStatus();
        if (!Integer.valueOf(STATUS_PENDING_PAYMENT).equals(currentStatus)
                && !Integer.valueOf(STATUS_PAID).equals(currentStatus)) {
            throw new ConflictException("当前订单状态不允许取消");
        }

        String reason = trimToNull(cancelReason);
        if (reason == null) {
            reason = "用户主动取消";
        } else if (reason.length() > MAX_REMARK_LENGTH) {
            reason = reason.substring(0, MAX_REMARK_LENGTH);
        }

        int updated = orderMapper.cancelOrderAtomically(orderId, userId, LocalDateTime.now(), reason);
        if (updated <= 0) {
            throw new ConflictException("订单状态已变更，取消失败");
        }
        return orderMapper.selectById(orderId);
    }

    private LocalDate parseAndValidateDepartureDate(String rawDate) {
        String dateText = trimToNull(rawDate);
        if (dateText == null) {
            throw new BadRequestException("出发日期不能为空");
        }
        if (!ISO_DATE_PATTERN.matcher(dateText).matches()) {
            throw new BadRequestException("出发日期格式不正确，应为 YYYY-MM-DD");
        }
        try {
            LocalDate date = LocalDate.parse(dateText);
            if (date.isBefore(LocalDate.now())) {
                throw new BadRequestException("出发日期不能早于今天");
            }
            return date;
        } catch (DateTimeParseException ex) {
            throw new BadRequestException("出发日期不是合法日期，应为 YYYY-MM-DD");
        }
    }

    private int validateAdultCount(Integer adultCount) {
        if (adultCount == null || adultCount < 1 || adultCount > MAX_PASSENGERS_PER_TYPE) {
            throw new BadRequestException("成人人数必须在 1-" + MAX_PASSENGERS_PER_TYPE + " 之间");
        }
        return adultCount;
    }

    private int validateChildCount(Integer childCount) {
        if (childCount == null) {
            return 0;
        }
        if (childCount < 0 || childCount > MAX_PASSENGERS_PER_TYPE) {
            throw new BadRequestException("儿童人数必须在 0-" + MAX_PASSENGERS_PER_TYPE + " 之间");
        }
        return childCount;
    }

    private String validateContactName(String rawName) {
        String name = trimToNull(rawName);
        if (name == null) {
            throw new BadRequestException("联系人姓名不能为空");
        }
        if (name.length() > MAX_CONTACT_NAME_LENGTH) {
            throw new BadRequestException("联系人姓名长度不能超过50个字符");
        }
        return name;
    }

    private String validateContactPhone(String rawPhone) {
        String phone = trimToNull(rawPhone);
        if (phone == null) {
            throw new BadRequestException("联系人电话不能为空");
        }
        if (phone.length() > MAX_CONTACT_PHONE_LENGTH || !PHONE_PATTERN.matcher(phone).matches()) {
            throw new BadRequestException("联系人电话格式不正确");
        }
        int digits = 0;
        for (int i = 0; i < phone.length(); i++) {
            char c = phone.charAt(i);
            if (c >= '0' && c <= '9') {
                digits++;
            }
        }
        if (digits < 7 || digits > 15) {
            throw new BadRequestException("联系人电话数字位数必须在7-15位之间");
        }
        return phone;
    }

    private String validateRemark(String rawRemark) {
        String remark = trimToNull(rawRemark);
        if (remark != null && remark.length() > MAX_REMARK_LENGTH) {
            throw new BadRequestException("订单备注长度不能超过500个字符");
        }
        return remark;
    }

    private String generateOrderNo(String prefix) {
        byte[] randomBytes = new byte[4];
        SECURE_RANDOM.nextBytes(randomBytes);
        char[] hex = new char[randomBytes.length * 2];
        for (int i = 0; i < randomBytes.length; i++) {
            int v = randomBytes[i] & 0xFF;
            hex[i * 2] = HEX_CHARS[v >>> 4];
            hex[i * 2 + 1] = HEX_CHARS[v & 0x0F];
        }
        return prefix + LocalDateTime.now().format(ORDER_NO_TIME_FORMAT) + new String(hex);
    }

    private String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
