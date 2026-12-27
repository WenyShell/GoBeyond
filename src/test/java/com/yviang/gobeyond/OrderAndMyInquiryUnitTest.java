package com.yviang.gobeyond;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.common.JwtUtil;
import com.yviang.gobeyond.controller.InquiryController;
import com.yviang.gobeyond.controller.OrderController;
import com.yviang.gobeyond.entity.Inquiry;
import com.yviang.gobeyond.entity.Order;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.GlobalExceptionHandler;
import com.yviang.gobeyond.interceptor.AuthInterceptor;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.mapper.InquiryMapper;
import com.yviang.gobeyond.mapper.OrderMapper;
import com.yviang.gobeyond.mapper.TourMapper;
import com.yviang.gobeyond.service.UserService;
import com.yviang.gobeyond.service.impl.InquiryServiceImpl;
import com.yviang.gobeyond.service.impl.OrderServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class OrderAndMyInquiryUnitTest {

    @Mock
    private OrderMapper orderMapper;
    @Mock
    private TourMapper tourMapper;
    @Mock
    private InquiryMapper inquiryMapper;
    @Mock
    private UserService userService;

    private MockMvc mockMvc;
    private User userAlice;
    private String aliceToken;

    @BeforeEach
    void setUp() {
        OrderServiceImpl orderService = new OrderServiceImpl(orderMapper, tourMapper);
        InquiryServiceImpl inquiryService = new InquiryServiceImpl(inquiryMapper);
        AuthInterceptor authInterceptor = new AuthInterceptor(userService, new ObjectMapper());

        mockMvc = MockMvcBuilders.standaloneSetup(
                        new OrderController(orderService, userService),
                        new InquiryController(inquiryService, userService)
                )
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(authInterceptor)
                .build();

        userAlice = new User();
        userAlice.setId(42L);
        userAlice.setUsername("alice");
        userAlice.setStatus(1);
        userAlice.setRole(0);

        aliceToken = JwtUtil.generateToken(42L, "alice");
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private void stubAliceAuth() {
        when(userService.getById(42L)).thenReturn(userAlice);
        lenient().when(userService.getCurrentUser()).thenAnswer(inv -> UserContext.get());
    }

    @Test
    void createOrder_recomputesTotalAmountOnServerAndIgnoresClientAmount() throws Exception {
        stubAliceAuth();

        Tour tour = new Tour();
        tour.setId(1L);
        tour.setTitle("三亚亚龙湾蔚蓝海岛5日纯玩游");
        tour.setImage("/images/gobeyond/dest-sanya.jpg");
        tour.setPrice(new BigDecimal("3000.00"));
        tour.setDuration("5天4晚");
        tour.setDurationDays(5);
        tour.setStatus(1);

        when(tourMapper.selectById(1L)).thenReturn(tour);
        when(orderMapper.insert(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(1001L);
            return 1;
        });
        when(orderMapper.selectById(1001L)).thenAnswer(inv -> {
            ArgumentCaptor<Order> cap = ArgumentCaptor.forClass(Order.class);
            verify(orderMapper, atLeastOnce()).insert(cap.capture());
            return cap.getValue();
        });

        String futureDate = LocalDate.now().plusDays(10).toString();
        String payload = """
                {
                  "tourId": 1,
                  "departureDate": "%s",
                  "adultCount": 2,
                  "childCount": 1,
                  "totalAmount": 0.01,
                  "userId": 9999,
                  "contactName": "张三",
                  "contactPhone": "13800138000",
                  "remark": "靠窗"
                }
                """.formatted(futureDate);

        // 2 * 3000 + 1 * 1500 = 7500.00
        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(1001))
                .andExpect(jsonPath("$.data.userId").value(42))
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(jsonPath("$.data.totalAmount").value(7500.00))
                .andExpect(jsonPath("$.data.payableAmount").value(7500.00))
                .andExpect(jsonPath("$.data.tourTitle").value("三亚亚龙湾蔚蓝海岛5日纯玩游"));

        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderMapper).insert(captor.capture());
        assertEquals(42L, captor.getValue().getUserId());
        assertEquals(new BigDecimal("7500.00"), captor.getValue().getTotalAmount());
    }

    @Test
    void orderStateMachine_payCancelAndAntiIdor() throws Exception {
        stubAliceAuth();

        Order pendingOrder = new Order();
        pendingOrder.setId(501L);
        pendingOrder.setUserId(42L);
        pendingOrder.setStatus(0);
        pendingOrder.setTotalAmount(new BigDecimal("3000.00"));

        Order paidOrder = new Order();
        paidOrder.setId(501L);
        paidOrder.setUserId(42L);
        paidOrder.setStatus(1);
        paidOrder.setPayStatus(1);

        Order cancelledOrder = new Order();
        cancelledOrder.setId(501L);
        cancelledOrder.setUserId(42L);
        cancelledOrder.setStatus(4);

        // 1. Pay pending order -> status 1
        when(orderMapper.selectById(501L)).thenReturn(pendingOrder, paidOrder);
        when(orderMapper.payOrderAtomically(eq(501L), eq(42L), any(), eq("alipay"), anyString())).thenReturn(1);

        mockMvc.perform(post("/api/orders/501/pay")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value(1));

        // 2. Re-pay already paid order -> 409
        when(orderMapper.selectById(501L)).thenReturn(paidOrder);
        mockMvc.perform(post("/api/orders/501/pay")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        // 3. Cancel paid order -> status 4
        when(orderMapper.selectById(501L)).thenReturn(paidOrder, cancelledOrder);
        when(orderMapper.cancelOrderAtomically(eq(501L), eq(42L), any(), anyString())).thenReturn(1);

        mockMvc.perform(post("/api/orders/501/cancel")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value(4));

        // 4. Cancel already cancelled order -> 409
        when(orderMapper.selectById(501L)).thenReturn(cancelledOrder);
        mockMvc.perform(put("/api/orders/501/cancel")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        // 5. Access another user's order -> 403
        Order otherOrder = new Order();
        otherOrder.setId(999L);
        otherOrder.setUserId(88L);
        otherOrder.setStatus(0);
        when(orderMapper.selectById(999L)).thenReturn(otherOrder);

        mockMvc.perform(get("/api/orders/999")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void myInquiriesAndInquiryDetail_enforceOwnershipAndReturnFields() throws Exception {
        stubAliceAuth();

        Inquiry mine = new Inquiry();
        mine.setId(701L);
        mine.setInquiryNo("INQ20261226001");
        mine.setUserId(42L);
        mine.setName("张三");
        mine.setPhone("13800138000");
        mine.setType("custom");
        mine.setDestination("川西");
        mine.setPeopleCount(2);
        mine.setContent("咨询川西行程");
        mine.setStatus(0);
        mine.setCreateTime(LocalDateTime.of(2026, 12, 26, 22, 0));

        Inquiry others = new Inquiry();
        others.setId(702L);
        others.setUserId(99L);

        when(inquiryMapper.selectByUserId(42L)).thenReturn(List.of(mine));
        when(inquiryMapper.selectById(701L)).thenReturn(mine);
        when(inquiryMapper.selectById(702L)).thenReturn(others);
        when(inquiryMapper.selectById(703L)).thenReturn(null);

        mockMvc.perform(get("/api/inquiries/mine")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data[0].id").value(701))
                .andExpect(jsonPath("$.data[0].inquiryNo").value("INQ20261226001"))
                .andExpect(jsonPath("$.data[0].createTime").isNotEmpty())
                .andExpect(jsonPath("$.data[0].createdAt").isNotEmpty());

        mockMvc.perform(get("/api/inquiries/701")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(701));

        mockMvc.perform(get("/api/inquiries/702")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/inquiries/703")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }
}
