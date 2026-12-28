package com.yviang.gobeyond;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.ai.AiAssistantService;
import com.yviang.gobeyond.ai.AiConfigService;
import com.yviang.gobeyond.ai.AiProperties;
import com.yviang.gobeyond.ai.AiSessionMemory;
import com.yviang.gobeyond.ai.AiToolContext;
import com.yviang.gobeyond.ai.AiTravelTools;
import com.yviang.gobeyond.ai.DynamicChatClientFactory;
import com.yviang.gobeyond.ai.dto.AiCard;
import com.yviang.gobeyond.ai.dto.AiChatRequest;
import com.yviang.gobeyond.common.JwtUtil;
import com.yviang.gobeyond.controller.AiAssistantController;
import com.yviang.gobeyond.dto.PageResult;
import com.yviang.gobeyond.dto.TourQueryRequest;
import com.yviang.gobeyond.entity.AiModelConfig;
import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Itinerary;
import com.yviang.gobeyond.entity.Order;
import com.yviang.gobeyond.entity.Tag;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.GlobalExceptionHandler;
import com.yviang.gobeyond.interceptor.AuthInterceptor;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.mapper.AiModelConfigMapper;
import com.yviang.gobeyond.mapper.DestinationMapper;
import com.yviang.gobeyond.mapper.InquiryMapper;
import com.yviang.gobeyond.mapper.ItineraryMapper;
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
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AiAssistantV2UnitTest {

    @Mock
    private AiModelConfigMapper aiModelConfigMapper;
    @Mock
    private DestinationService destinationService;
    @Mock
    private DestinationMapper destinationMapper;
    @Mock
    private TagService tagService;
    @Mock
    private TourService tourService;
    @Mock
    private TourMapper tourMapper;
    @Mock
    private ItineraryMapper itineraryMapper;
    @Mock
    private OrderMapper orderMapper;
    @Mock
    private InquiryMapper inquiryMapper;
    @Mock
    private UserService userService;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private AiTravelTools aiTravelTools;
    private AiAssistantService aiAssistantService;
    private MockMvc mockMvc;

    private User alice;
    private String aliceToken;
    private Destination sanyaDest;
    private Destination chuanxiDest;
    private Tour sanyaTour;
    private Tour chuanxiTour;
    private Itinerary sanyaDay1;
    private Itinerary sanyaDay2;

    @BeforeEach
    void setUp() {
        lenient().when(aiModelConfigMapper.selectByConfigKey(AiConfigService.DEFAULT_CONFIG_KEY)).thenReturn(null);

        AiProperties aiProperties = new AiProperties();
        aiProperties.setProvider("deepseek");
        aiProperties.setBaseUrl("https://api.deepseek.com");
        aiProperties.setApiKey("");
        aiProperties.setModel("deepseek-chat");
        aiProperties.setTemperature(0.7);
        aiProperties.setMaxTokens(2048);

        DynamicChatClientFactory factory = new DynamicChatClientFactory();
        AiConfigService aiConfigService = new AiConfigService(aiProperties, aiModelConfigMapper, factory);
        AiSessionMemory aiSessionMemory = new AiSessionMemory();

        OrderServiceImpl orderService = new OrderServiceImpl(orderMapper, tourMapper);
        InquiryServiceImpl inquiryService = new InquiryServiceImpl(inquiryMapper);

        aiTravelTools = new AiTravelTools(
                destinationService, tagService, tourService, orderService, inquiryService,
                tourMapper, destinationMapper, itineraryMapper
        );
        aiAssistantService = new AiAssistantService(
                aiConfigService, factory, aiTravelTools, aiSessionMemory,
                destinationService, tourService, orderService, inquiryService
        );

        AuthInterceptor authInterceptor = new AuthInterceptor(userService, objectMapper);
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

        sanyaDest = new Destination();
        sanyaDest.setId(1L);
        sanyaDest.setName("三亚");
        sanyaDest.setProvince("海南省");
        sanyaDest.setPrice(new BigDecimal("2999.00"));
        sanyaDest.setDuration("5天4晚");
        sanyaDest.setHighlights("[\"亚龙湾\",\"蜈支洲岛\",\"天涯海角\"]");
        sanyaDest.setTips("注意热带海岛防晒与补水");

        chuanxiDest = new Destination();
        chuanxiDest.setId(7L);
        chuanxiDest.setName("川西");
        chuanxiDest.setProvince("四川省");
        chuanxiDest.setPrice(new BigDecimal("3680.00"));
        chuanxiDest.setDuration("5天4晚");
        chuanxiDest.setHighlights("[\"四姑娘山\",\"稻城亚丁\",\"鱼子西\"]");
        chuanxiDest.setTips("高原地区注意预防高反与早晚保暖");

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
        sanyaTour.setHighlights("[\"亚龙湾\",\"蜈支洲岛\",\"南山文化旅游区\"]");
        sanyaTour.setStatus(1);
        sanyaTour.setTags(List.of(purePlay));

        chuanxiTour = new Tour();
        chuanxiTour.setId(7L);
        chuanxiTour.setDestinationId(7L);
        chuanxiTour.setDestinationName("川西");
        chuanxiTour.setTitle("川西环线5日雪山摄影游");
        chuanxiTour.setPrice(new BigDecimal("3680.00"));
        chuanxiTour.setDuration("5天4晚");
        chuanxiTour.setDurationDays(5);
        chuanxiTour.setRating(new BigDecimal("4.9"));
        chuanxiTour.setBookingCount(86);
        chuanxiTour.setHighlights("[\"四姑娘山\",\"新都桥\",\"鱼子西日落\"]");
        chuanxiTour.setStatus(1);
        chuanxiTour.setTags(List.of(purePlay));

        sanyaDay1 = new Itinerary();
        sanyaDay1.setTourId(1L);
        sanyaDay1.setDayNumber(1);
        sanyaDay1.setTitle("抵达三亚 · 椰梦长廊日落");
        sanyaDay1.setContent("专车接机入住海景酒店，傍晚漫步三亚湾椰梦长廊。");
        sanyaDay1.setScenicSpots("[\"三亚湾\",\"椰梦长廊\"]");
        sanyaDay1.setAccommodation("三亚湾一线海景酒店");
        sanyaDay1.setTips("首日注意防晒与轻松休整");

        sanyaDay2 = new Itinerary();
        sanyaDay2.setTourId(1L);
        sanyaDay2.setDayNumber(2);
        sanyaDay2.setTitle("蜈支洲岛全天畅玩");
        sanyaDay2.setContent("乘船登岛体验玻璃海与潜水上岸项目。");
        sanyaDay2.setScenicSpots("[\"蜈支洲岛\",\"情人桥\"]");
        sanyaDay2.setAccommodation("亚龙湾度假酒店");
        sanyaDay2.setTips("提前准备泳衣与手机防水袋");

        lenient().when(destinationMapper.selectAllActive()).thenReturn(List.of(sanyaDest, chuanxiDest));
        lenient().when(destinationService.getAllActive()).thenReturn(List.of(sanyaDest, chuanxiDest));
        lenient().when(tagService.getAllTags()).thenReturn(List.of(purePlay));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
        AiToolContext.clear();
        aiAssistantService.shutdownExecutor();
    }

    @Test
    @SuppressWarnings("unchecked")
    void generateCustomItinerary_toolAndLocalFallback_produceCompletePayload() throws Exception {
        when(tourMapper.selectByDestinationId(1L)).thenReturn(List.of(sanyaTour));
        when(itineraryMapper.selectByTourId(1L)).thenReturn(List.of(sanyaDay1, sanyaDay2));

        // 1. 直接调用 @Tool 验证真实行程节点与预算拆分
        AiToolContext.init();
        String toolSummary = aiTravelTools.generateCustomItinerary("三亚", 5, new BigDecimal("6000"), 2, "休闲");
        assertTrue(toolSummary.contains("三亚5日定制行程方案"));
        assertEquals(1, AiToolContext.getCards().size());

        AiCard card = AiToolContext.getCards().get(0);
        assertEquals("custom_itinerary", card.getType());
        Map<String, Object> payload = card.getPayload();
        assertNotNull(payload);
        assertEquals("三亚", payload.get("destinationName"));
        assertEquals(5, payload.get("days"));
        assertEquals(2, payload.get("travelers"));
        assertEquals(6000, payload.get("totalBudget"));

        List<Map<String, Object>> breakdown = (List<Map<String, Object>>) payload.get("budgetBreakdown");
        assertNotNull(breakdown);
        assertFalse(breakdown.isEmpty());
        int sum = breakdown.stream().mapToInt(r -> ((Number) r.get("amount")).intValue()).sum();
        assertEquals(6000, sum);
        assertNotNull(breakdown.get(0).get("label"));
        assertNotNull(breakdown.get(0).get("note"));

        List<Map<String, Object>> dailyPlan = (List<Map<String, Object>>) payload.get("dailyPlan");
        assertNotNull(dailyPlan);
        assertEquals(5, dailyPlan.size());
        assertEquals(1, dailyPlan.get(0).get("day"));
        assertEquals("抵达三亚 · 椰梦长廊日落", dailyPlan.get(0).get("title"));
        assertEquals("三亚湾一线海景酒店", dailyPlan.get(0).get("stay"));
        assertNotNull(dailyPlan.get(0).get("morning"));
        assertNotNull(dailyPlan.get(0).get("afternoon"));
        assertNotNull(dailyPlan.get(0).get("evening"));
        assertNotNull(dailyPlan.get(0).get("tip"));
        AiToolContext.clear();

        // 2. 通过 local-fallback 对话接口触发定制行程单
        when(tourMapper.selectByDestinationId(7L)).thenReturn(List.of(chuanxiTour));
        when(itineraryMapper.selectByTourId(7L)).thenReturn(List.of());

        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "v2-itin", "message": "帮我制定一份川西5天定制行程单，预算6000，2个人" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cards[0].type").value("custom_itinerary"))
                .andExpect(jsonPath("$.data.cards[0].payload.destinationName").value("川西"))
                .andExpect(jsonPath("$.data.cards[0].payload.days").value(5))
                .andExpect(jsonPath("$.data.cards[0].payload.travelers").value(2))
                .andExpect(jsonPath("$.data.cards[0].payload.totalBudget").value(6000))
                .andExpect(jsonPath("$.data.cards[0].payload.budgetBreakdown", hasSize(greaterThanOrEqualTo(4))))
                .andExpect(jsonPath("$.data.cards[0].payload.dailyPlan", hasSize(5)))
                .andExpect(jsonPath("$.data.followUps", hasSize(3)))
                .andExpect(jsonPath("$.data.pageLink.path").value("/destination/7"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void generatePackingChecklist_differentiatesPlateauAndIsland_andSupportsLocalFallback() throws Exception {
        // 1. 高原目的地（川西）：验证防高反/防寒装备与唯一 id
        AiToolContext.init();
        aiTravelTools.generatePackingChecklist("川西", 5, "秋季");
        AiCard plateauCard = AiToolContext.getCards().get(0);
        assertEquals("packing_checklist", plateauCard.getType());
        Map<String, Object> plateauPayload = plateauCard.getPayload();
        assertEquals("川西", plateauPayload.get("destinationName"));
        assertEquals(5, plateauPayload.get("days"));
        assertEquals("秋季", plateauPayload.get("season"));

        List<Map<String, Object>> groups = (List<Map<String, Object>>) plateauPayload.get("groups");
        assertNotNull(groups);
        assertTrue(groups.size() >= 4);

        Set<String> seenIds = new HashSet<>();
        StringBuilder allTexts = new StringBuilder();
        for (Map<String, Object> g : groups) {
            assertNotNull(g.get("category"));
            List<Map<String, Object>> items = (List<Map<String, Object>>) g.get("items");
            assertFalse(items.isEmpty());
            for (Map<String, Object> item : items) {
                String id = (String) item.get("id");
                String text = (String) item.get("text");
                assertNotNull(id);
                assertNotNull(text);
                assertTrue(item.get("essential") instanceof Boolean);
                assertTrue(seenIds.add(id), "Duplicate packing item id: " + id);
                allTexts.append(text).append(" ");
            }
        }
        assertTrue(allTexts.toString().contains("氧气瓶") || allTexts.toString().contains("高反"));
        assertTrue(allTexts.toString().contains("冲锋衣"));
        AiToolContext.clear();

        // 2. 海岛目的地（三亚）通过 local-fallback 触发：验证防晒/涉水装备与 followUps/pageLink
        MvcResult result = mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "v2-pack", "message": "去三亚5天夏季需要带什么打包清单" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cards[0].type").value("packing_checklist"))
                .andExpect(jsonPath("$.data.cards[0].payload.destinationName").value("三亚"))
                .andExpect(jsonPath("$.data.cards[0].payload.season").value("夏季"))
                .andExpect(jsonPath("$.data.cards[0].payload.groups[0].items[0].id").exists())
                .andExpect(jsonPath("$.data.cards[0].payload.groups[0].items[0].essential").value(true))
                .andExpect(jsonPath("$.data.followUps", hasSize(3)))
                .andExpect(jsonPath("$.data.pageLink.path").value("/destination/1"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertTrue(body.contains("防晒") && body.contains("泳衣"));
    }

    @Test
    void followUpsAndPageLink_returnedForTourSearchWithQueryParams() throws Exception {
        when(tourService.queryTours(any(TourQueryRequest.class)))
                .thenReturn(PageResult.of(List.of(sanyaTour), 1, 1, 10));

        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "v2-search", "message": "帮我找三亚5000以内5天游的线路" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cards[0].type").value("tour_list"))
                .andExpect(jsonPath("$.data.followUps", hasSize(3)))
                .andExpect(jsonPath("$.data.pageLink.path").value("/tours"))
                .andExpect(jsonPath("$.data.pageLink.query.destinationId").value(1))
                .andExpect(jsonPath("$.data.pageLink.query.maxPrice").value("5000"))
                .andExpect(jsonPath("$.data.pageLink.query.minDays").value(4))
                .andExpect(jsonPath("$.data.pageLink.query.maxDays").value(6));
    }

    @Test
    void chatStream_sseEmitsStatusDeltaDoneInOrderWithCardsFollowUpsAndPageLink() throws Exception {
        when(tourMapper.selectByDestinationId(7L)).thenReturn(List.of(chuanxiTour));
        when(itineraryMapper.selectByTourId(7L)).thenReturn(List.of());

        MvcResult asyncResult = mockMvc.perform(post("/api/ai/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "v2-sse-1", "message": "帮我制定一份川西5天定制行程单，预算6000，2个人" }
                                """))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult finalResult = mockMvc.perform(asyncDispatch(asyncResult))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn();

        String rawSse = finalResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<SseFrame> frames = parseSseFrames(rawSse);

        List<String> eventNames = frames.stream().map(f -> f.event).toList();
        assertTrue(eventNames.contains("status"), "Missing status event: " + rawSse);
        assertTrue(eventNames.contains("delta"), "Missing delta event: " + rawSse);
        assertTrue(eventNames.contains("done"), "Missing done event: " + rawSse);

        int firstStatusIdx = eventNames.indexOf("status");
        int firstDeltaIdx = eventNames.indexOf("delta");
        int doneIdx = eventNames.lastIndexOf("done");
        assertTrue(firstStatusIdx < firstDeltaIdx && firstDeltaIdx < doneIdx,
                "Expected status -> delta -> done order, got: " + eventNames);

        // 验证 delta 拼接后与 done.reply 一致
        StringBuilder streamedText = new StringBuilder();
        for (SseFrame f : frames) {
            if ("delta".equals(f.event)) {
                JsonNode node = objectMapper.readTree(f.data);
                streamedText.append(node.get("text").asText());
            }
        }

        SseFrame doneFrame = frames.get(doneIdx);
        JsonNode doneJson = objectMapper.readTree(doneFrame.data);
        assertEquals("v2-sse-1", doneJson.get("sessionId").asText());
        assertEquals("local-fallback", doneJson.get("mode").asText());
        assertEquals(doneJson.get("reply").asText(), streamedText.toString());
        assertEquals("custom_itinerary", doneJson.get("cards").get(0).get("type").asText());
        assertEquals(3, doneJson.get("followUps").size());
        assertEquals("/destination/7", doneJson.get("pageLink").get("path").asText());
    }

    @Test
    void chatStream_propagatesAuthenticatedUserContext_handlesInvalidTokenAndEmptyMessage() throws Exception {
        // 1. 携带有效 Token 调用 SSE 接口查询我的订单 -> 异步线程成功读取 UserContext 返回 my_records
        when(userService.getById(42L)).thenReturn(alice);
        Order sampleOrder = new Order();
        sampleOrder.setId(99L);
        sampleOrder.setOrderNo("GB202612270099");
        sampleOrder.setTourId(1L);
        sampleOrder.setTourTitle("三亚5日纯玩游");
        sampleOrder.setDepartureDate(LocalDate.now().plusDays(5));
        sampleOrder.setTotalAmount(new BigDecimal("6000.00"));
        sampleOrder.setStatus(1);
        when(orderMapper.selectByUserId(42L)).thenReturn(List.of(sampleOrder));
        when(inquiryMapper.selectByUserId(42L)).thenReturn(List.of());

        MvcResult authAsync = mockMvc.perform(post("/api/ai/chat/stream")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "v2-sse-auth", "message": "查一下我的订单" }
                                """))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult authFinal = mockMvc.perform(asyncDispatch(authAsync))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn();

        List<SseFrame> authFrames = parseSseFrames(authFinal.getResponse().getContentAsString(StandardCharsets.UTF_8));
        SseFrame authDone = authFrames.stream().filter(f -> "done".equals(f.event)).findFirst().orElseThrow();
        JsonNode authDoneJson = objectMapper.readTree(authDone.data);
        assertEquals("my_records", authDoneJson.get("cards").get(0).get("type").asText());
        assertEquals("GB202612270099", authDoneJson.get("cards").get(0).get("orders").get(0).get("orderNo").asText());

        // 2. 携带无效 Token 访问 SSE -> 静默按匿名处理，返回 200 SSE + auth_required（绝不报 401）
        MvcResult anonAsync = mockMvc.perform(post("/api/ai/chat/stream")
                        .header("Authorization", "Bearer invalid.jwt.token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "v2-sse-anon", "message": "查一下我的订单" }
                                """))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult anonFinal = mockMvc.perform(asyncDispatch(anonAsync))
                .andExpect(status().isOk())
                .andReturn();

        List<SseFrame> anonFrames = parseSseFrames(anonFinal.getResponse().getContentAsString(StandardCharsets.UTF_8));
        SseFrame anonDone = anonFrames.stream().filter(f -> "done".equals(f.event)).findFirst().orElseThrow();
        JsonNode anonDoneJson = objectMapper.readTree(anonDone.data);
        assertEquals("auth_required", anonDoneJson.get("cards").get(0).get("type").asText());

        // 3. 空消息 -> 安全推送 error 事件并结束，不抛未捕获异常
        MvcResult errAsync = mockMvc.perform(post("/api/ai/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "v2-sse-err", "message": "   " }
                                """))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult errFinal = mockMvc.perform(asyncDispatch(errAsync))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("event:error")))
                .andReturn();

        List<SseFrame> errFrames = parseSseFrames(errFinal.getResponse().getContentAsString(StandardCharsets.UTF_8));
        SseFrame errFrame = errFrames.stream().filter(f -> "error".equals(f.event)).findFirst().orElseThrow();
        JsonNode errJson = objectMapper.readTree(errFrame.data);
        assertEquals("对话消息不能为空", errJson.get("message").asText());
    }

    @Test
    void chatStream_clearsCurrentThreadUserContextAfterReturningEmitter() {
        AiAssistantService mockAiService = mock(AiAssistantService.class);
        AiConfigService mockConfigService = mock(AiConfigService.class);
        AiAssistantController controller = new AiAssistantController(mockAiService, mockConfigService);

        AiChatRequest request = new AiChatRequest();
        request.setSessionId("sse-ctx-clear-ok");
        request.setMessage("查一下我的订单");
        SseEmitter expectedEmitter = new SseEmitter();
        when(mockAiService.chatStream(request, alice, "visitor-ctx-ok")).thenReturn(expectedEmitter);

        MockHttpServletResponse response = new MockHttpServletResponse();
        UserContext.set(alice);
        assertSame(alice, UserContext.get());

        SseEmitter actualEmitter = controller.chatStream(request, "visitor-ctx-ok", response);

        assertSame(expectedEmitter, actualEmitter);
        assertEquals("UTF-8", response.getCharacterEncoding());
        verify(mockAiService).chatStream(request, alice, "visitor-ctx-ok");
        assertNull(UserContext.get(), "chatStream 返回 SseEmitter 后必须立即清理当前 Servlet 线程的 UserContext");
    }

    @Test
    void chatStream_clearsCurrentThreadUserContextWhenServiceThrows() {
        AiAssistantService mockAiService = mock(AiAssistantService.class);
        AiConfigService mockConfigService = mock(AiConfigService.class);
        AiAssistantController controller = new AiAssistantController(mockAiService, mockConfigService);

        AiChatRequest request = new AiChatRequest();
        request.setSessionId("sse-ctx-clear-err");
        request.setMessage("查一下我的订单");
        when(mockAiService.chatStream(request, alice, "visitor-ctx-err"))
                .thenThrow(new IllegalStateException("SSE executor unavailable"));

        MockHttpServletResponse response = new MockHttpServletResponse();
        UserContext.set(alice);
        assertSame(alice, UserContext.get());

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> controller.chatStream(request, "visitor-ctx-err", response)
        );

        assertEquals("SSE executor unavailable", ex.getMessage());
        assertNull(UserContext.get(), "chatStream 抛出异常时 finally 块也必须清理当前线程的 UserContext");
    }

    @Test
    @SuppressWarnings("unchecked")
    void generateCustomItineraryAndGetTourDetail_formatMealsAndJsonColumnsWithoutRawJson() {
        Itinerary day1 = new Itinerary();
        day1.setTourId(1L);
        day1.setDayNumber(1);
        day1.setTitle("抵达三亚 · 椰梦长廊");
        day1.setContent("专车接机入住海景酒店，傍晚漫步三亚湾。");
        day1.setScenicSpots("[\"三亚湾\",\"椰梦长廊\"]");
        day1.setMeals("{\"breakfast\": true, \"lunch\": true, \"dinner\": true}");
        day1.setAccommodation("三亚湾一线海景酒店");
        day1.setTips("[\"注意防晒\",\"多补充水分\"]");

        Itinerary day2 = new Itinerary();
        day2.setTourId(1L);
        day2.setDayNumber(2);
        day2.setTitle("蜈支洲岛畅玩");
        day2.setContent("乘船登岛体验玻璃海与潜水项目。");
        day2.setScenicSpots("[\"蜈支洲岛\",\"情人桥\"]");
        day2.setMeals("{\"breakfast\": true, \"lunch\": false, \"dinner\": false}");
        day2.setAccommodation("亚龙湾度假酒店");

        Itinerary day3 = new Itinerary();
        day3.setTourId(1L);
        day3.setDayNumber(3);
        day3.setTitle("热带天堂森林公园");
        day3.setContent("打卡过江龙索桥与全海景玻璃栈道。");
        day3.setScenicSpots("[\"热带天堂森林公园\"]");
        day3.setActivities("[\"雨林漫步\",\"高空索桥\"]");
        day3.setMeals("{\"breakfast\": false, \"lunch\": false, \"dinner\": false}");
        day3.setAccommodation("亚龙湾度假酒店");

        Itinerary day4 = new Itinerary();
        day4.setTourId(1L);
        day4.setDayNumber(4);
        day4.setTitle("南山文化与天涯海角");
        day4.setContent("游览南山海上观音与天涯海角景区。");
        day4.setScenicSpots("[\"南山文化旅游区\",\"天涯海角\"]");
        day4.setMeals("{\"lunch\": true, \"dinner\": false, \"breakfast\": true}");
        day4.setAccommodation("海棠湾精品酒店");

        Itinerary day5 = new Itinerary();
        day5.setTourId(1L);
        day5.setDayNumber(5);
        day5.setTitle("自由购物 · 返程");
        day5.setContent("前往免税城自由选购伴手礼后送机。");
        day5.setMeals("含酒店自助早餐，晚上自由逛夜市");
        day5.setAccommodation("返程温馨的家");

        List<Itinerary> fiveDays = List.of(day1, day2, day3, day4, day5);
        when(tourMapper.selectByDestinationId(1L)).thenReturn(List.of(sanyaTour));
        when(itineraryMapper.selectByTourId(1L)).thenReturn(fiveDays);

        // 1. 验证 custom_itinerary 卡片任意字段均无原始 JSON 或英文餐饮键名
        AiToolContext.init();
        aiTravelTools.generateCustomItinerary("三亚", 5, new BigDecimal("6000"), 2, "休闲");
        AiCard card = AiToolContext.getCards().get(0);
        assertEquals("custom_itinerary", card.getType());

        List<Map<String, Object>> dailyPlan = (List<Map<String, Object>>) card.getPayload().get("dailyPlan");
        assertEquals(5, dailyPlan.size());
        assertEquals("含早、午、晚餐", dailyPlan.get(0).get("evening"));
        assertEquals("注意防晒、多补充水分", dailyPlan.get(0).get("tip"));
        assertEquals("含早餐，午晚餐自理，晚上可自由觅食", dailyPlan.get(1).get("evening"));
        assertEquals("餐饮自理，晚上自由觅食", dailyPlan.get(2).get("evening"));
        assertEquals("含早餐、午餐，晚餐可自由品尝当地美食", dailyPlan.get(3).get("evening"));
        assertEquals("含酒店自助早餐，晚上自由逛夜市", dailyPlan.get(4).get("evening"));

        for (Map<String, Object> day : dailyPlan) {
            for (String field : List.of("title", "morning", "afternoon", "evening", "stay", "tip")) {
                String value = String.valueOf(day.get(field));
                assertFalse(value.contains("breakfast"), "Leaked raw 'breakfast' in " + field + ": " + value);
                assertFalse(value.contains("lunch"), "Leaked raw 'lunch' in " + field + ": " + value);
                assertFalse(value.contains("dinner"), "Leaked raw 'dinner' in " + field + ": " + value);
                assertFalse(value.contains("{") || value.contains("}"), "Leaked JSON braces in " + field + ": " + value);
                assertFalse(value.contains("[") || value.contains("]"), "Leaked JSON brackets in " + field + ": " + value);
            }
        }
        AiToolContext.clear();

        // 2. 同步验证 getTourDetail 返回文本也不包含原始餐饮 JSON 或数组 JSON
        sanyaTour.setIncludes("[\"往返接送机\",\"4晚海景酒店\",\"首道景区门票\"]");
        sanyaTour.setExcludes("[\"个人消费\",\"单房差\"]");
        sanyaTour.setItineraries(fiveDays);
        when(tourService.getById(1L)).thenReturn(sanyaTour);

        AiToolContext.init();
        String detailText = aiTravelTools.getTourDetail(1L);
        assertTrue(detailText.contains("含早餐、午餐，晚餐可自由品尝当地美食"));
        assertTrue(detailText.contains("含早、午、晚餐"));
        assertTrue(detailText.contains("往返接送机、4晚海景酒店、首道景区门票"));
        assertTrue(detailText.contains("个人消费、单房差"));
        assertFalse(detailText.contains("breakfast"));
        assertFalse(detailText.contains("lunch"));
        assertFalse(detailText.contains("dinner"));
        assertFalse(detailText.contains("{") || detailText.contains("}"));
        assertFalse(detailText.contains("[") || detailText.contains("]"));
        AiToolContext.clear();

        // 3. 验证 formatMealsText 边界兼容（空值、纯中文、部分组合）
        assertEquals("", aiTravelTools.formatMealsText(null));
        assertEquals("", aiTravelTools.formatMealsText("   "));
        assertEquals("含早餐、晚餐，午餐自理",
                aiTravelTools.formatMealsText("{\"breakfast\":true,\"lunch\":false,\"dinner\":true}"));
        assertEquals("含午餐、晚餐，早餐自理",
                aiTravelTools.formatMealsText("{\"breakfast\":false,\"lunch\":true,\"dinner\":true}"));
        assertEquals("含早餐、午餐", aiTravelTools.formatMealsText("[\"早餐\",\"午餐\"]"));
    }

    private List<SseFrame> parseSseFrames(String raw) {
        List<SseFrame> frames = new ArrayList<>();
        String[] blocks = raw.split("\\r?\\n\\r?\\n");
        for (String block : blocks) {
            if (block.isBlank()) {
                continue;
            }
            String event = null;
            StringBuilder data = new StringBuilder();
            for (String line : block.split("\\r?\\n")) {
                if (line.startsWith("event:")) {
                    event = line.substring(6).trim();
                } else if (line.startsWith("data:")) {
                    if (data.length() > 0) {
                        data.append('\n');
                    }
                    data.append(line.substring(5).trim());
                }
            }
            if (event != null) {
                frames.add(new SseFrame(event, data.toString()));
            }
        }
        return frames;
    }

    private record SseFrame(String event, String data) {
    }
}
