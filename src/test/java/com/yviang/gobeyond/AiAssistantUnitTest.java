package com.yviang.gobeyond;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.ai.AiAssistantService;
import com.yviang.gobeyond.ai.AiConfigService;
import com.yviang.gobeyond.ai.AiProperties;
import com.yviang.gobeyond.ai.AiSessionMemory;
import com.yviang.gobeyond.ai.AiToolContext;
import com.yviang.gobeyond.ai.AiTravelTools;
import com.yviang.gobeyond.ai.DynamicChatClientFactory;
import com.yviang.gobeyond.ai.EffectiveAiConfig;
import com.yviang.gobeyond.common.JwtUtil;
import com.yviang.gobeyond.controller.AiAssistantController;
import com.yviang.gobeyond.dto.PageResult;
import com.yviang.gobeyond.dto.TourQueryRequest;
import com.yviang.gobeyond.entity.AiModelConfig;
import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Inquiry;
import com.yviang.gobeyond.entity.Itinerary;
import com.yviang.gobeyond.entity.Order;
import com.yviang.gobeyond.entity.Tag;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.GlobalExceptionHandler;
import com.yviang.gobeyond.interceptor.AuthInterceptor;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.mapper.AiModelConfigMapper;
import com.yviang.gobeyond.mapper.InquiryMapper;
import com.yviang.gobeyond.mapper.OrderMapper;
import com.yviang.gobeyond.mapper.TourMapper;
import com.yviang.gobeyond.service.DestinationService;
import com.yviang.gobeyond.service.TagService;
import com.yviang.gobeyond.service.TourService;
import com.yviang.gobeyond.service.UserService;
import com.yviang.gobeyond.service.impl.InquiryServiceImpl;
import com.yviang.gobeyond.service.impl.OrderServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AiAssistantUnitTest {

    @Mock
    private AiModelConfigMapper aiModelConfigMapper;
    @Mock
    private DestinationService destinationService;
    @Mock
    private TagService tagService;
    @Mock
    private TourService tourService;
    @Mock
    private TourMapper tourMapper;
    @Mock
    private OrderMapper orderMapper;
    @Mock
    private InquiryMapper inquiryMapper;
    @Mock
    private UserService userService;

    private AiProperties aiProperties;
    private DynamicChatClientFactory dynamicChatClientFactory;
    private AiConfigService aiConfigService;
    private AiTravelTools aiTravelTools;
    private AiAssistantService aiAssistantService;
    private MockMvc mockMvc;

    private AtomicReference<AiModelConfig> dbConfigStore;
    private User alice;
    private String aliceToken;
    private User admin;
    private String adminToken;
    private Tour sanyaTour;
    private Tour jiuzhaiTour;
    private Destination sanyaDest;
    private Destination jiuzhaiDest;

    @BeforeEach
    void setUp() {
        dbConfigStore = new AtomicReference<>(null);
        lenient().when(aiModelConfigMapper.selectByConfigKey(AiConfigService.DEFAULT_CONFIG_KEY))
                .thenAnswer(inv -> dbConfigStore.get());
        lenient().when(aiModelConfigMapper.upsert(any(AiModelConfig.class))).thenAnswer(inv -> {
            AiModelConfig cfg = inv.getArgument(0);
            dbConfigStore.set(cfg);
            return 1;
        });
        lenient().when(aiModelConfigMapper.deleteByConfigKey(AiConfigService.DEFAULT_CONFIG_KEY)).thenAnswer(inv -> {
            dbConfigStore.set(null);
            return 1;
        });

        aiProperties = new AiProperties();
        aiProperties.setProvider("deepseek");
        aiProperties.setBaseUrl("https://api.deepseek.com");
        aiProperties.setApiKey("");
        aiProperties.setModel("deepseek-chat");
        aiProperties.setTemperature(0.7);
        aiProperties.setMaxTokens(2048);

        dynamicChatClientFactory = spy(new DynamicChatClientFactory());
        aiConfigService = new AiConfigService(aiProperties, aiModelConfigMapper, dynamicChatClientFactory);
        AiSessionMemory aiSessionMemory = new AiSessionMemory();

        OrderServiceImpl orderService = new OrderServiceImpl(orderMapper, tourMapper);
        InquiryServiceImpl inquiryService = new InquiryServiceImpl(inquiryMapper);

        aiTravelTools = new AiTravelTools(
                destinationService, tagService, tourService, orderService, inquiryService, tourMapper
        );
        aiAssistantService = new AiAssistantService(
                aiConfigService, dynamicChatClientFactory, aiTravelTools, aiSessionMemory,
                destinationService, tourService, orderService, inquiryService
        );

        AuthInterceptor authInterceptor = new AuthInterceptor(userService, new ObjectMapper());
        mockMvc = MockMvcBuilders.standaloneSetup(new AiAssistantController(aiAssistantService, aiConfigService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(authInterceptor)
                .build();

        alice = new User();
        alice.setId(42L);
        alice.setUsername("alice");
        alice.setRealName("爱丽丝");
        alice.setPhone("13800138000");
        alice.setEmail("alice@gobeyond.com");
        alice.setStatus(1);
        alice.setRole(0);
        aliceToken = JwtUtil.generateToken(42L, "alice");

        // /api/ai/config* 由共享 AuthInterceptor 强制要求管理员角色（role=1）
        admin = new User();
        admin.setId(7L);
        admin.setUsername("admin");
        admin.setStatus(1);
        admin.setRole(1);
        adminToken = JwtUtil.generateToken(7L, "admin");
        lenient().when(userService.getById(7L)).thenReturn(admin);

        sanyaDest = new Destination();
        sanyaDest.setId(1L);
        sanyaDest.setName("三亚");
        sanyaDest.setProvince("海南省");
        sanyaDest.setPrice(new BigDecimal("2999.00"));
        sanyaDest.setDuration("5天4晚");
        sanyaDest.setRating(new BigDecimal("4.8"));
        sanyaDest.setBestTime("11月-次年4月");
        sanyaDest.setDescription("热带天堂，碧海蓝天");

        jiuzhaiDest = new Destination();
        jiuzhaiDest.setId(3L);
        jiuzhaiDest.setName("九寨沟");
        jiuzhaiDest.setProvince("四川省");
        jiuzhaiDest.setPrice(new BigDecimal("4299.00"));
        jiuzhaiDest.setDuration("4天3晚");
        jiuzhaiDest.setRating(new BigDecimal("4.9"));
        jiuzhaiDest.setBestTime("9月-11月");
        jiuzhaiDest.setDescription("人间仙境，五彩斑斓");

        Tag purePlay = new Tag();
        purePlay.setId(17L);
        purePlay.setName("纯玩团");
        purePlay.setType("tour");

        sanyaTour = new Tour();
        sanyaTour.setId(1L);
        sanyaTour.setDestinationId(1L);
        sanyaTour.setDestinationName("三亚");
        sanyaTour.setTitle("三亚5日纯玩游");
        sanyaTour.setPrice(new BigDecimal("3000.00"));
        sanyaTour.setDuration("5天4晚");
        sanyaTour.setDurationDays(5);
        sanyaTour.setRating(new BigDecimal("4.8"));
        sanyaTour.setBookingCount(128);
        sanyaTour.setImage("/images/sanya.jpg");
        sanyaTour.setHighlights("[\"亚龙湾\",\"天涯海角\",\"蜈支洲岛\"]");
        sanyaTour.setIncludes("[\"住宿\",\"餐饮\",\"门票\"]");
        sanyaTour.setExcludes("[\"往返大交通\"]");
        sanyaTour.setStatus(1);
        sanyaTour.setTags(List.of(purePlay));

        Itinerary day1 = new Itinerary();
        day1.setDayNumber(1);
        day1.setTitle("抵达三亚");
        day1.setContent("专车接机入住海景酒店，自由漫步三亚湾。");
        sanyaTour.setItineraries(List.of(day1));

        jiuzhaiTour = new Tour();
        jiuzhaiTour.setId(3L);
        jiuzhaiTour.setDestinationId(3L);
        jiuzhaiTour.setDestinationName("九寨沟");
        jiuzhaiTour.setTitle("九寨沟4日深度摄影游");
        jiuzhaiTour.setPrice(new BigDecimal("3899.00"));
        jiuzhaiTour.setDuration("4天3晚");
        jiuzhaiTour.setDurationDays(4);
        jiuzhaiTour.setRating(new BigDecimal("4.9"));
        jiuzhaiTour.setBookingCount(95);
        jiuzhaiTour.setImage("/images/jiuzhai.jpg");
        jiuzhaiTour.setHighlights("[\"五花海\",\"长海\",\"诺日朗瀑布\"]");
        jiuzhaiTour.setStatus(1);
        jiuzhaiTour.setTags(List.of(purePlay));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
        AiToolContext.clear();
    }

    @Test
    void configLifecycle_maskKey_preserveExistingKey_reset_andTestWithoutKey() throws Exception {
        // 1. 默认配置读取
        mockMvc.perform(get("/api/ai/config").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.provider").value("deepseek"))
                .andExpect(jsonPath("$.data.hasApiKey").value(false))
                .andExpect(jsonPath("$.data.apiKeyMasked").value(""))
                .andExpect(jsonPath("$.data.source").value("default"))
                .andExpect(jsonPath("$.data.presets", hasSize(5)))
                .andExpect(jsonPath("$.data.apiKey").doesNotExist());

        // 2. 未填 Key 测试返回 ok=false
        mockMvc.perform(post("/api/ai/config/test")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(false))
                .andExpect(jsonPath("$.data.latencyMs").value(0))
                .andExpect(jsonPath("$.data.message").value("请先填写 API Key"));

        // 3. 更新配置写入 Key，返回脱敏 Key 且绝不暴露明文
        String secretKey = "sk-secret-key-1234567890";
        mockMvc.perform(put("/api/ai/config")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "provider": "openai",
                                  "baseUrl": "https://api.openai.com/v1/chat/completions/",
                                  "apiKey": "%s",
                                  "model": "gpt-4o-mini",
                                  "temperature": 0.5,
                                  "maxTokens": 1024
                                }
                                """.formatted(secretKey)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.provider").value("openai"))
                .andExpect(jsonPath("$.data.baseUrl").value("https://api.openai.com/v1"))
                .andExpect(jsonPath("$.data.model").value("gpt-4o-mini"))
                .andExpect(jsonPath("$.data.hasApiKey").value(true))
                .andExpect(jsonPath("$.data.apiKeyMasked").value("****"))
                .andExpect(jsonPath("$.data.source").value("database"))
                .andExpect(content().string(not(containsString(secretKey))));

        // 4. 再次更新不传 apiKey（空串），应保留已有 Key
        mockMvc.perform(put("/api/ai/config")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "provider": "openai",
                                  "baseUrl": "https://api.openai.com/v1/",
                                  "apiKey": "",
                                  "model": "gpt-4o",
                                  "temperature": 0.6,
                                  "maxTokens": 2048
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.model").value("gpt-4o"))
                .andExpect(jsonPath("$.data.hasApiKey").value(true))
                .andExpect(jsonPath("$.data.apiKeyMasked").value("****"));
        assertEquals(secretKey, dbConfigStore.get().getApiKey());

        // 5. 重置配置回到默认
        mockMvc.perform(post("/api/ai/config/reset").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.source").value("default"))
                .andExpect(jsonPath("$.data.provider").value("deepseek"))
                .andExpect(jsonPath("$.data.hasApiKey").value(false));
    }

    @Test
    void toolsUnit_sixToolsCoverRealDataAuthAndDraftWithoutDbWrite() {
        when(destinationService.getAllActive()).thenReturn(List.of(sanyaDest, jiuzhaiDest));
        when(tagService.getAllTags()).thenReturn(sanyaTour.getTags());
        when(tourService.queryTours(any(TourQueryRequest.class)))
                .thenReturn(PageResult.of(List.of(sanyaTour, jiuzhaiTour), 2, 1, 10));
        when(tourService.getById(1L)).thenReturn(sanyaTour);
        when(tourMapper.selectById(1L)).thenReturn(sanyaTour);

        // 1 & 2 & 3: destinations, search, detail
        AiToolContext.init();
        String destSummary = aiTravelTools.listDestinationsAndTags();
        String searchSummary = aiTravelTools.searchTours("纯玩", "三亚", new BigDecimal("5000"), 3, 7);
        String detailSummary = aiTravelTools.getTourDetail(1L);
        assertEquals(true, destSummary.contains("三亚") && destSummary.contains("九寨沟"));
        assertEquals(true, searchSummary.contains("三亚5日纯玩游"));
        assertEquals(true, detailSummary.contains("Day 1"));
        assertEquals(3, AiToolContext.getSteps().size());
        assertEquals(2, AiToolContext.getCards().size());
        AiToolContext.clear();

        // 4a: getMyRecords unauthenticated -> auth_required
        AiToolContext.init();
        aiTravelTools.getMyRecords();
        assertEquals("auth_required", AiToolContext.getCards().get(0).getType());
        assertEquals("/login", AiToolContext.getCards().get(0).getRedirect());
        AiToolContext.clear();

        // 4b: getMyRecords authenticated -> my_records
        UserContext.set(alice);
        Order sampleOrder = new Order();
        sampleOrder.setId(99L);
        sampleOrder.setOrderNo("GB202612270001");
        sampleOrder.setTourId(1L);
        sampleOrder.setTourTitle("三亚5日纯玩游");
        sampleOrder.setDepartureDate(LocalDate.now().plusDays(5));
        sampleOrder.setTotalAmount(new BigDecimal("6000.00"));
        sampleOrder.setStatus(0);
        when(orderMapper.selectByUserId(42L)).thenReturn(List.of(sampleOrder));

        Inquiry sampleInq = new Inquiry();
        sampleInq.setId(88L);
        sampleInq.setInquiryNo("INQ202612270001");
        sampleInq.setUserId(42L);
        sampleInq.setType("custom");
        sampleInq.setDestination("三亚");
        sampleInq.setContent("想定制亲子游");
        sampleInq.setStatus(0);
        sampleInq.setCreateTime(LocalDateTime.now());
        when(inquiryMapper.selectByUserId(42L)).thenReturn(List.of(sampleInq));

        AiToolContext.init();
        aiTravelTools.getMyRecords();
        assertEquals("my_records", AiToolContext.getCards().get(0).getType());
        assertEquals(1, AiToolContext.getCards().get(0).getOrders().size());
        assertEquals(1, AiToolContext.getCards().get(0).getInquiries().size());
        AiToolContext.clear();

        // 5: draftOrder -> server-side price (2 * 3000 + 1 * 1500 = 7500.00), NO DB write
        AiToolContext.init();
        aiTravelTools.draftOrder(1L, LocalDate.now().plusDays(10).toString(), 2, 1, null, null, "靠窗");
        assertEquals("order_draft", AiToolContext.getCards().get(0).getType());
        assertEquals(new BigDecimal("7500.00"), AiToolContext.getCards().get(0).getPayload().get("totalAmount"));
        assertEquals("爱丽丝", AiToolContext.getCards().get(0).getPayload().get("contactName"));
        verify(orderMapper, never()).insert(any(Order.class));
        AiToolContext.clear();

        // 6: draftInquiry -> inquiry_draft, NO DB write
        AiToolContext.init();
        aiTravelTools.draftInquiry(1L, "三亚", "product", null, null, "2027-01-15", 3, "5000/人", "咨询排期");
        assertEquals("inquiry_draft", AiToolContext.getCards().get(0).getType());
        assertEquals("tour_detail", AiToolContext.getCards().get(0).getPayload().get("source"));
        assertEquals(1L, AiToolContext.getCards().get(0).getPayload().get("sourceId"));
        verify(inquiryMapper, never()).insert(any(Inquiry.class));
        AiToolContext.clear();
    }

    @Test
    void localFallback_routesIntentsAndSupportsOptionalAuthAndSessionClear() throws Exception {
        MockHttpSession guest = new MockHttpSession();
        when(destinationService.getAllActive()).thenReturn(List.of(sanyaDest, jiuzhaiDest));
        when(tagService.getAllTags()).thenReturn(sanyaTour.getTags());
        when(tourService.getHotTours(any(Integer.class))).thenReturn(List.of(sanyaTour, jiuzhaiTour));
        when(tourService.queryTours(any(TourQueryRequest.class)))
                .thenReturn(PageResult.of(List.of(sanyaTour), 1, 1, 10));
        when(tourMapper.selectById(1L)).thenReturn(sanyaTour);

        // 1. 目的地查询（匿名 + 无效 Token 也应静默按匿名处理，不报 401）
        mockMvc.perform(post("/api/ai/chat")
                        .session(guest)
                        .header("Authorization", "Bearer invalid.jwt.token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "sess-1", "message": "有哪些目的地可以去玩？" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mode").value("local-fallback"))
                .andExpect(jsonPath("$.data.sessionId").value("sess-1"))
                .andExpect(jsonPath("$.data.cards[0].type").value("tour_list"))
                .andExpect(jsonPath("$.data.reply", containsString("当前使用本地数据引擎")));

        // 2. 线路对比 -> tour_compare
        mockMvc.perform(post("/api/ai/chat")
                        .session(guest)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "sess-1", "message": "帮我对比一下三亚和九寨沟" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cards[0].type").value("tour_compare"));

        // 3. 匿名查我的记录 -> auth_required
        mockMvc.perform(post("/api/ai/chat")
                        .session(guest)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "sess-1", "message": "查一下我的订单" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cards[0].type").value("auth_required"))
                .andExpect(jsonPath("$.data.cards[0].redirect").value("/login"));

        // 4. 登录态查我的记录 -> my_records（登录用户会话归属为 userId，与匿名访客会话隔离）
        when(userService.getById(42L)).thenReturn(alice);
        when(orderMapper.selectByUserId(42L)).thenReturn(List.of());
        when(inquiryMapper.selectByUserId(42L)).thenReturn(List.of());
        mockMvc.perform(post("/api/ai/chat")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "sess-alice", "message": "查一下我的订单" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cards[0].type").value("my_records"));

        // 5. 下单草稿 -> order_draft
        mockMvc.perform(post("/api/ai/chat")
                        .session(guest)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "sess-1", "message": "帮我预订线路1，2个人" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cards[0].type").value("order_draft"))
                .andExpect(jsonPath("$.data.cards[0].payload.totalAmount").value(6000.00));

        // 6. 定制咨询草稿 -> inquiry_draft
        mockMvc.perform(post("/api/ai/chat")
                        .session(guest)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "sess-1", "message": "我要定制三亚行程，联系顾问" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cards[0].type").value("inquiry_draft"));

        // 7. 清空会话记忆（DELETE /api/ai/sessions/** 必须登录；跨 Owner 清空返回 403；本人会话成功）
        mockMvc.perform(delete("/api/ai/sessions/sess-1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(delete("/api/ai/sessions/sess-1")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(delete("/api/ai/sessions/sess-alice")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void allConfigRoutesRequireAnAdministrator() throws Exception {
        when(userService.getById(42L)).thenReturn(alice);
        assertConfigDenied(get("/api/ai/config"), 401, null);
        assertConfigDenied(get("/api/ai/config"), 403, "Bearer " + aliceToken);
        assertConfigDenied(put("/api/ai/config").contentType(MediaType.APPLICATION_JSON).content("{}"), 401, null);
        assertConfigDenied(put("/api/ai/config").contentType(MediaType.APPLICATION_JSON).content("{}"), 403, "Bearer " + aliceToken);
        assertConfigDenied(post("/api/ai/config/reset"), 401, null);
        assertConfigDenied(post("/api/ai/config/reset"), 403, "Bearer " + aliceToken);
        assertConfigDenied(post("/api/ai/config/test").contentType(MediaType.APPLICATION_JSON).content("{}"), 401, null);
        assertConfigDenied(post("/api/ai/config/test").contentType(MediaType.APPLICATION_JSON).content("{}"), 403, "Bearer " + aliceToken);
    }

    private void assertConfigDenied(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                                    int code, String authorization) throws Exception {
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        mockMvc.perform(request).andExpect(status().is(code)).andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void chatStreamAndClearEnforceSessionOwnership() throws Exception {
        when(userService.getById(42L)).thenReturn(alice);
        MockHttpSession guest = new MockHttpSession();
        MockHttpSession stranger = new MockHttpSession();
        String guestId = "guest-conversation";
        mockMvc.perform(post("/api/ai/chat").session(guest)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"guest-conversation\",\"message\":\"你好\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sessionId").value(guestId));

        // 其他匿名 Servlet 会话与登录用户不得读取/清空访客会话
        mockMvc.perform(post("/api/ai/chat").session(stranger)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"guest-conversation\",\"message\":\"你好\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(post("/api/ai/chat/stream").accept(MediaType.TEXT_EVENT_STREAM).session(stranger)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"guest-conversation\",\"message\":\"你好\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(post("/api/ai/chat")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"guest-conversation\",\"message\":\"你好\"}"))
                .andExpect(status().isForbidden());

        // 登录用户的会话仅本人可清空（管理员账号也不得跨 Owner 清空）
        mockMvc.perform(post("/api/ai/chat")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"account-conversation\",\"message\":\"你好\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/ai/sessions/account-conversation")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(delete("/api/ai/sessions/account-conversation")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void chatStreamAndClearShareGuestAndAccountOwnership() throws Exception {
        when(userService.getById(42L)).thenReturn(alice);
        MockHttpSession stranger = new MockHttpSession();
        String guestId = "guest-conversation";
        MvcResult first = mockMvc.perform(chatRequest("/api/ai/chat", guestId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.sessionId").value(guestId)).andReturn();
        MockHttpSession guest = (MockHttpSession) first.getRequest().getSession(false);
        assertNotNull(guest);

        mockMvc.perform(chatRequest("/api/ai/chat", guestId).session(stranger))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(chatRequest("/api/ai/chat/stream", guestId).accept(MediaType.TEXT_EVENT_STREAM).session(stranger))
                .andExpect(status().isForbidden()).andExpect(request().asyncNotStarted())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(403));
        // DELETE /api/ai/sessions/** 不在可选鉴权白名单：未登录一律 401；登录后跨 Owner 一律 403
        mockMvc.perform(delete("/api/ai/sessions/" + guestId)).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/ai/sessions/" + guestId).session(stranger)).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/ai/sessions/" + guestId).session(guest)).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/ai/sessions/" + guestId).session(guest).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(chatRequest("/api/ai/chat", guestId).session(guest).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());

        MvcResult stream = mockMvc.perform(chatRequest("/api/ai/chat/stream", guestId).session(guest))
                .andExpect(request().asyncStarted()).andReturn();
        mockMvc.perform(asyncDispatch(stream)).andExpect(status().isOk()).andExpect(content().string(containsString("event:done")));

        String accountId = "account-conversation";
        mockMvc.perform(chatRequest("/api/ai/chat", accountId).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/ai/sessions/" + accountId).session(guest)).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/ai/sessions/" + accountId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/ai/sessions/" + accountId).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk());
    }

    private static MockHttpServletRequestBuilder chatRequest(String path, String sessionId) {
        return post(path).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sessionId":"%s", "message":"你好"}
                        """.formatted(sessionId));
    }

    @Test
    void providerErrorsAreGenericInBothChatResponses() throws Exception {
        String fixture = "provider-test-credential";
        AiModelConfig config = new AiModelConfig();
        config.setBaseUrl("https://provider.example/v1");
        config.setApiKey(fixture);
        dbConfigStore.set(config);
        doThrow(new IllegalStateException(fixture)).when(dynamicChatClientFactory).getOrCreateChatClient(any());

        MvcResult first = mockMvc.perform(chatRequest("/api/ai/chat", "external-chat"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mode").value("spring-ai"))
                .andExpect(jsonPath("$.data.reply", containsString("外部大模型调用暂时失败")))
                .andExpect(content().string(not(containsString(fixture))))
                .andReturn();
        MockHttpSession guest = (MockHttpSession) first.getRequest().getSession(false);
        MvcResult stream = mockMvc.perform(chatRequest("/api/ai/chat/stream", "external-chat").session(guest))
                .andExpect(request().asyncStarted()).andReturn();
        mockMvc.perform(asyncDispatch(stream)).andExpect(status().isOk())
                .andExpect(content().string(containsString("外部大模型调用暂时失败")))
                .andExpect(content().string(not(containsString(fixture))));
    }

    @Test
    void confirmActions_requireAuth401_andPersistWhenAuthenticated() throws Exception {
        String futureDate = LocalDate.now().plusDays(12).toString();
        String orderBody = """
                {
                  "tourId": 1,
                  "departureDate": "%s",
                  "adultCount": 2,
                  "childCount": 1,
                  "contactName": "爱丽丝",
                  "contactPhone": "13800138000"
                }
                """.formatted(futureDate);
        String inquiryBody = """
                {
                  "name": "爱丽丝",
                  "phone": "13800138000",
                  "type": "product",
                  "destination": "三亚",
                  "peopleCount": 2,
                  "content": "想了解三亚5日游排期",
                  "source": "tour_detail",
                  "sourceId": 1
                }
                """;

        // 未登录严格拦截返回 401
        mockMvc.perform(post("/api/ai/actions/confirm-order")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        mockMvc.perform(post("/api/ai/actions/confirm-inquiry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inquiryBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        // 登录后成功落库并返回回执卡
        when(userService.getById(42L)).thenReturn(alice);
        when(tourMapper.selectById(1L)).thenReturn(sanyaTour);
        AtomicReference<Order> savedOrder = new AtomicReference<>();
        when(orderMapper.insert(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(501L);
            o.setCreateTime(LocalDateTime.now());
            savedOrder.set(o);
            return 1;
        });
        when(orderMapper.selectById(501L)).thenAnswer(inv -> savedOrder.get());

        mockMvc.perform(post("/api/ai/actions/confirm-order")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.card.type").value("order_receipt"))
                .andExpect(jsonPath("$.data.card.payload.id").value(501))
                .andExpect(jsonPath("$.data.card.payload.totalAmount").value(7500.00));

        AtomicReference<Inquiry> savedInquiry = new AtomicReference<>();
        when(inquiryMapper.insert(any(Inquiry.class))).thenAnswer(inv -> {
            Inquiry inq = inv.getArgument(0);
            inq.setId(601L);
            inq.setCreateTime(LocalDateTime.now());
            savedInquiry.set(inq);
            return 1;
        });
        when(inquiryMapper.selectById(601L)).thenAnswer(inv -> savedInquiry.get());

        mockMvc.perform(post("/api/ai/actions/confirm-inquiry")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inquiryBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.card.type").value("inquiry_receipt"))
                .andExpect(jsonPath("$.data.card.payload.id").value(601))
                .andExpect(jsonPath("$.data.card.payload.content", containsString("[source=tour_detail id=1]")));
    }

    @Test
    void dynamicChatClientFactory_buildsAndCachesSpringAiOpenAiChatModelAndChatClient() {
        // Base URL 规范化验证
        assertEquals("https://api.deepseek.com", DynamicChatClientFactory.normalizeBaseUrl("https://api.deepseek.com/"));
        assertEquals("https://api.openai.com/v1", DynamicChatClientFactory.normalizeBaseUrl("https://api.openai.com"));
        assertEquals("https://api.openai.com/v1", DynamicChatClientFactory.normalizeBaseUrl("https://api.openai.com/v1/v1/"));
        assertEquals("https://api.openai.com/v1", DynamicChatClientFactory.normalizeBaseUrl("https://api.openai.com/v1/chat/completions"));
        assertEquals("https://open.bigmodel.cn/api/paas/v4", DynamicChatClientFactory.normalizeBaseUrl("https://open.bigmodel.cn/api/paas/v4/"));
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1",
                DynamicChatClientFactory.normalizeBaseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1/"));

        EffectiveAiConfig cfg = EffectiveAiConfig.builder()
                .provider("deepseek")
                .baseUrl("https://api.deepseek.com/")
                .apiKey("sk-unit-test-dummy-key-9999")
                .model("deepseek-chat")
                .temperature(0.7)
                .maxTokens(2048)
                .source("database")
                .build();

        OpenAiChatModel model1 = dynamicChatClientFactory.getOrCreateChatModel(cfg);
        OpenAiChatModel model2 = dynamicChatClientFactory.getOrCreateChatModel(cfg);
        ChatClient client = dynamicChatClientFactory.getOrCreateChatClient(cfg);

        assertNotNull(model1);
        assertSame(model1, model2);
        assertNotNull(client);
        assertEquals(1, dynamicChatClientFactory.getCacheSize());

        dynamicChatClientFactory.invalidateCache();
        assertEquals(0, dynamicChatClientFactory.getCacheSize());
    }
}
