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
import com.yviang.gobeyond.common.JwtUtil;
import com.yviang.gobeyond.controller.AiAssistantController;
import com.yviang.gobeyond.dto.PageResult;
import com.yviang.gobeyond.dto.TourQueryRequest;
import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Inquiry;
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
import com.yviang.gobeyond.recommend.RecommendationService;
import com.yviang.gobeyond.recommend.dto.PersonalizedRecommendationResponse;
import com.yviang.gobeyond.recommend.dto.RecommendQuery;
import com.yviang.gobeyond.recommend.dto.RecommendedTourVO;
import com.yviang.gobeyond.recommend.dto.UserProfileSummaryVO;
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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GoBeyond 第 2 阶段：Spring AI 助理与混合推荐引擎联动、稳定卡片 ID 与动态追问专项单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AiAssistantRecommendationUnitTest {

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
    @Mock
    private RecommendationService recommendationService;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private AiTravelTools aiTravelTools;
    private AiAssistantService aiAssistantService;
    private MockMvc mockMvc;

    private User alice;
    private String aliceToken;
    private Destination sanyaDest;
    private Destination jiuzhaiDest;
    private Destination chuanxiDest;
    private Tour sanyaTour;
    private Tour jiuzhaiTour;
    private Tour chuanxiTour;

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
                tourMapper, destinationMapper, itineraryMapper, recommendationService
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

        jiuzhaiDest = new Destination();
        jiuzhaiDest.setId(3L);
        jiuzhaiDest.setName("九寨沟");
        jiuzhaiDest.setProvince("四川省");
        jiuzhaiDest.setPrice(new BigDecimal("3899.00"));
        jiuzhaiDest.setDuration("4天3晚");

        chuanxiDest = new Destination();
        chuanxiDest.setId(7L);
        chuanxiDest.setName("川西");
        chuanxiDest.setProvince("四川省");
        chuanxiDest.setPrice(new BigDecimal("3680.00"));
        chuanxiDest.setDuration("5天4晚");

        Tag purePlay = new Tag();
        purePlay.setId(17L);
        purePlay.setName("纯玩团");
        purePlay.setType("tour");

        Tag island = new Tag();
        island.setId(18L);
        island.setName("海岛度假");
        island.setType("tour");

        sanyaTour = new Tour();
        sanyaTour.setId(1L);
        sanyaTour.setDestinationId(1L);
        sanyaTour.setDestinationName("三亚");
        sanyaTour.setTitle("三亚5日纯玩海岛游");
        sanyaTour.setPrice(new BigDecimal("3000.00"));
        sanyaTour.setDuration("5天4晚");
        sanyaTour.setDurationDays(5);
        sanyaTour.setRating(new BigDecimal("4.8"));
        sanyaTour.setBookingCount(128);
        sanyaTour.setStatus(1);
        sanyaTour.setTags(List.of(purePlay, island));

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
        jiuzhaiTour.setStatus(1);
        jiuzhaiTour.setTags(List.of(purePlay));

        chuanxiTour = new Tour();
        chuanxiTour.setId(7L);
        chuanxiTour.setDestinationId(7L);
        chuanxiTour.setDestinationName("川西");
        chuanxiTour.setTitle("川西环线5日雪山纯玩游");
        chuanxiTour.setPrice(new BigDecimal("3680.00"));
        chuanxiTour.setDuration("5天4晚");
        chuanxiTour.setDurationDays(5);
        chuanxiTour.setRating(new BigDecimal("4.9"));
        chuanxiTour.setBookingCount(86);
        chuanxiTour.setStatus(1);
        chuanxiTour.setTags(List.of(purePlay));

        lenient().when(destinationMapper.selectAllActive()).thenReturn(List.of(sanyaDest, jiuzhaiDest, chuanxiDest));
        lenient().when(destinationService.getAllActive()).thenReturn(List.of(sanyaDest, jiuzhaiDest, chuanxiDest));
        lenient().when(tagService.getAllTags()).thenReturn(List.of(purePlay, island));
        lenient().when(tourService.getAllActive()).thenReturn(List.of(sanyaTour, jiuzhaiTour, chuanxiTour));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
        AiToolContext.clear();
        aiAssistantService.shutdownExecutor();
    }

    @Test
    @SuppressWarnings("unchecked")
    void recommendPersonalizedTours_passesIdentityAndFormatsReasonMatchTagsAndPageLink() {
        UserContext.set(alice);
        List<String> statusEvents = new ArrayList<>();
        AiToolContext.init(statusEvents::add, "visitor-abc-123");

        RecommendedTourVO vo1 = RecommendedTourVO.builder()
                .tour(sanyaTour)
                .strategy("active_hybrid")
                .reasonText("AI猜你喜欢：契合你常看的海岛纯玩且当季气候舒适非常适合近期出发")
                .reasonTone("brand")
                .matchTags(List.of("纯玩团", "海岛度假", "纯玩团", "多出来的标签"))
                .build();
        RecommendedTourVO vo2 = RecommendedTourVO.builder()
                .tour(chuanxiTour)
                .strategy("active_hybrid")
                .reasonText("符合你的5天舒适预算偏好")
                .reasonTone("accent")
                .matchTags(List.of("纯玩团", "雪山"))
                .build();

        PersonalizedRecommendationResponse resp = PersonalizedRecommendationResponse.builder()
                .strategy("active_hybrid")
                .isPersonalized(true)
                .profileSummary(UserProfileSummaryVO.builder()
                        .mode("active")
                        .hasExplicitPreferences(true)
                        .behaviorCount(6)
                        .build())
                .items(List.of(vo1, vo2))
                .build();

        when(recommendationService.recommendForUser(eq(42L), eq("visitor-abc-123"), any(RecommendQuery.class)))
                .thenReturn(resp);

        String summary = aiTravelTools.recommendPersonalizedTours(null, new BigDecimal("4000"), 4, 6, "纯玩团、海岛度假", 4);

        ArgumentCaptor<RecommendQuery> queryCaptor = ArgumentCaptor.forClass(RecommendQuery.class);
        verify(recommendationService).recommendForUser(eq(42L), eq("visitor-abc-123"), queryCaptor.capture());
        RecommendQuery captured = queryCaptor.getValue();
        assertEquals("ai", captured.getScene());
        assertEquals("comfort", captured.getBudgetLevel());
        assertEquals("medium", captured.getDaysRange());
        assertEquals(List.of("纯玩团", "海岛度假"), captured.getTags());

        // SSE 进度推送校验
        assertTrue(statusEvents.contains("正在结合您的偏好与浏览记录挑选线路..."));

        // 卡片结构、稳定 ID、recommendReason <= 18 字去 AI 味、matchTags <= 2 校验
        assertEquals(1, AiToolContext.getCards().size());
        AiCard card = AiToolContext.getCards().get(0);
        assertEquals("tour_list", card.getType());
        assertNotNull(card.getId());
        assertTrue(card.getId().startsWith("tour-list-rec-"));
        assertEquals(2, card.getItems().size());

        Map<String, Object> item1 = card.getItems().get(0);
        String reason1 = (String) item1.get("recommendReason");
        assertNotNull(reason1);
        assertTrue(reason1.length() <= 18, "recommendReason exceeds 18 chars: " + reason1);
        assertFalse(reason1.contains("猜你喜欢"));
        assertFalse(reason1.contains("AI"));
        List<String> tags1 = (List<String>) item1.get("matchTags");
        assertEquals(List.of("纯玩团", "海岛度假"), tags1);

        // pageLink 校验（/tours?sort=match）
        Map<String, Object> pageLink = AiToolContext.getPageLink();
        assertNotNull(pageLink);
        assertEquals("/tours", pageLink.get("path"));
        Map<String, Object> linkQuery = (Map<String, Object>) pageLink.get("query");
        assertEquals("match", linkQuery.get("sort"));
        assertEquals("4000", linkQuery.get("maxPrice"));

        // 文本摘要诚实说明个性化来源
        assertTrue(summary.contains("旅行偏好"));
        assertTrue(summary.contains("浏览与收藏记录"));
    }

    @Test
    void exploreSimilarTours_supportsTourIdAndDestinationResolution() {
        List<String> statusEvents = new ArrayList<>();
        AiToolContext.init(statusEvents::add, "visitor-sim-001");

        when(tourMapper.selectById(1L)).thenReturn(sanyaTour);
        when(recommendationService.recommendSimilarTours(eq(1L), isNull(), eq("visitor-sim-001"), eq(3)))
                .thenReturn(List.of(
                        RecommendedTourVO.builder()
                                .tour(chuanxiTour)
                                .strategy("similar_tour")
                                .reasonText("同属5日纯玩深度行程")
                                .matchTags(List.of("纯玩团", "雪山"))
                                .build(),
                        RecommendedTourVO.builder()
                                .tour(jiuzhaiTour)
                                .strategy("similar_tour")
                                .reasonText("相近价位与高口碑体验")
                                .matchTags(List.of("纯玩团"))
                                .build()
                ));

        // 1. 按 tourId 直接查询
        String summaryById = aiTravelTools.exploreSimilarTours(1L, null, 3);
        assertTrue(statusEvents.contains("正在检索风格与玩法相近的替代线路..."));
        assertTrue(summaryById.contains("三亚5日纯玩海岛游"));
        assertTrue(summaryById.contains("同属5日纯玩深度行程"));
        assertEquals(1, AiToolContext.getCards().size());
        AiCard card = AiToolContext.getCards().get(0);
        assertEquals("tour_list", card.getType());
        assertNotNull(card.getId());
        assertEquals(2, card.getItems().size());
        assertEquals("同属5日纯玩深度行程", card.getItems().get(0).get("recommendReason"));
        AiToolContext.clear();

        // 2. 按 destinationName 自动定位基准线路再查相似
        AiToolContext.init(null, "visitor-sim-002");
        when(recommendationService.recommendSimilarTours(eq(1L), isNull(), eq("visitor-sim-002"), eq(3)))
                .thenReturn(List.of(
                        RecommendedTourVO.builder()
                                .tour(jiuzhaiTour)
                                .strategy("similar_tour")
                                .reasonText("同样适合纯玩慢游")
                                .matchTags(List.of("纯玩团"))
                                .build()
                ));

        String summaryByDest = aiTravelTools.exploreSimilarTours(null, "三亚", 3);
        assertTrue(summaryByDest.contains("九寨沟4日深度摄影游"));
        assertEquals(1, AiToolContext.getCards().size());
        verify(recommendationService).recommendSimilarTours(eq(1L), isNull(), eq("visitor-sim-002"), eq(3));
    }

    @Test
    void localFallback_routesSimilarPersonalizedCompareAndDefaultFallbackWithVisitorHeader() throws Exception {
        // 1. 相似/平替路由（带 tourId 时绝不能被 getTourDetail 截胡）
        when(tourMapper.selectById(1L)).thenReturn(sanyaTour);
        when(recommendationService.recommendSimilarTours(eq(1L), isNull(), eq("vis-header-01"), eq(3)))
                .thenReturn(List.of(
                        RecommendedTourVO.builder()
                                .tour(chuanxiTour)
                                .strategy("similar_tour")
                                .reasonText("同为5日纯玩线路")
                                .matchTags(List.of("纯玩团"))
                                .build()
                ));

        mockMvc.perform(post("/api/ai/chat")
                        .header("X-Visitor-Id", "vis-header-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "rec-s1", "message": "有没有和线路1类似的平替？" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cards[0].type").value("tour_list"))
                .andExpect(jsonPath("$.data.cards[0].id").isNotEmpty())
                .andExpect(jsonPath("$.data.cards[0].items[0].id").value(7))
                .andExpect(jsonPath("$.data.cards[0].items[0].recommendReason").value("同为5日纯玩线路"))
                .andExpect(jsonPath("$.data.followUps", hasSize(3)))
                .andExpect(jsonPath("$.data.pageLink.path").value("/tours"))
                .andExpect(jsonPath("$.data.pageLink.query.sort").value("match"));

        // 2. 个性化推荐路由（未登录冷启动如实说明，不冒充个性化画像）
        PersonalizedRecommendationResponse coldResp = PersonalizedRecommendationResponse.builder()
                .strategy("cold_start")
                .isPersonalized(false)
                .profileSummary(UserProfileSummaryVO.builder()
                        .mode("cold")
                        .hasExplicitPreferences(false)
                        .behaviorCount(0)
                        .build())
                .items(List.of(
                        RecommendedTourVO.builder()
                                .tour(sanyaTour)
                                .strategy("cold_start")
                                .reasonText("当季海岛避寒优选")
                                .matchTags(List.of("纯玩团", "海岛度假"))
                                .build(),
                        RecommendedTourVO.builder()
                                .tour(chuanxiTour)
                                .strategy("cold_start")
                                .reasonText("5日雪山轻度环线")
                                .matchTags(List.of("纯玩团"))
                                .build()
                ))
                .build();
        when(recommendationService.recommendForUser(isNull(), eq("vis-header-02"), any(RecommendQuery.class)))
                .thenReturn(coldResp);

        mockMvc.perform(post("/api/ai/chat")
                        .header("X-Visitor-Id", "vis-header-02")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "rec-s2", "message": "最近去哪玩好？帮我推荐4000以内纯玩线路" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reply", containsString("当季时令")))
                .andExpect(jsonPath("$.data.reply", not(containsString("大数据洞察"))))
                .andExpect(jsonPath("$.data.cards[0].type").value("tour_list"))
                .andExpect(jsonPath("$.data.cards[0].items", hasSize(2)))
                .andExpect(jsonPath("$.data.cards[0].items[0].recommendReason").value("当季海岛避寒优选"))
                .andExpect(jsonPath("$.data.cards[0].items[0].matchTags", hasSize(2)))
                .andExpect(jsonPath("$.data.pageLink.path").value("/tours"))
                .andExpect(jsonPath("$.data.pageLink.query.sort").value("match"))
                .andExpect(jsonPath("$.data.followUps", hasSize(3)))
                .andExpect(jsonPath("$.data.followUps[0]", containsString("对比前两条线路")))
                .andExpect(jsonPath("$.data.followUps[2]", containsString("登录后可自动记住偏好")));

        // 3. 对比意图优先于推荐意图
        when(tourService.queryTours(any(TourQueryRequest.class)))
                .thenReturn(PageResult.of(List.of(sanyaTour), 1, 1, 10));
        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "rec-s3", "message": "帮我对比三亚和九寨沟，推荐选哪个" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cards[0].type").value("tour_compare"));

        // 4. 默认兜底也走 recommendPersonalizedTours(limit=4)
        when(recommendationService.recommendForUser(isNull(), eq("vis-header-04"), any(RecommendQuery.class)))
                .thenReturn(coldResp);
        mockMvc.perform(post("/api/ai/chat")
                        .header("X-Visitor-Id", "vis-header-04")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "rec-s4", "message": "你好呀，随便逛逛看看" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cards[0].type").value("tour_list"))
                .andExpect(jsonPath("$.data.pageLink.query.sort").value("match"));

        ArgumentCaptor<RecommendQuery> defaultQueryCaptor = ArgumentCaptor.forClass(RecommendQuery.class);
        verify(recommendationService).recommendForUser(isNull(), eq("vis-header-04"), defaultQueryCaptor.capture());
        assertEquals(4, defaultQueryCaptor.getValue().getLimit());

        // 确认同步请求结束后 ThreadLocal 已彻底清理
        assertNull(AiToolContext.getVisitorId());
        assertNull(AiToolContext.getRecommendationMeta());
    }

    @Test
    void chatStream_propagatesVisitorIdAndAuthenticatedUserAndDynamicFollowUpsForConfiguredProfile() throws Exception {
        when(userService.getById(42L)).thenReturn(alice);
        PersonalizedRecommendationResponse activeResp = PersonalizedRecommendationResponse.builder()
                .strategy("active_hybrid")
                .isPersonalized(true)
                .profileSummary(UserProfileSummaryVO.builder()
                        .mode("active")
                        .hasExplicitPreferences(true)
                        .behaviorCount(5)
                        .build())
                .items(List.of(
                        RecommendedTourVO.builder()
                                .tour(sanyaTour)
                                .strategy("active_hybrid")
                                .reasonText("契合你的海岛纯玩偏好")
                                .matchTags(List.of("纯玩团", "海岛度假"))
                                .build(),
                        RecommendedTourVO.builder()
                                .tour(chuanxiTour)
                                .strategy("active_hybrid")
                                .reasonText("常看同价位雪山线路")
                                .matchTags(List.of("纯玩团"))
                                .build()
                ))
                .build();
        when(recommendationService.recommendForUser(eq(42L), eq("vis-sse-888"), any(RecommendQuery.class)))
                .thenReturn(activeResp);

        MvcResult asyncResult = mockMvc.perform(post("/api/ai/chat/stream")
                        .header("Authorization", "Bearer " + aliceToken)
                        .header("X-Visitor-Id", "vis-sse-888")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "sessionId": "rec-sse-1", "message": "帮我推荐几条适合我的线路" }
                                """))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult finalResult = mockMvc.perform(asyncDispatch(asyncResult))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn();

        String rawSse = finalResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(rawSse.contains("正在结合您的偏好与浏览记录挑选线路..."));

        JsonNode doneJson = extractDonePayload(rawSse);
        assertEquals("tour_list", doneJson.get("cards").get(0).get("type").asText());
        assertEquals("契合你的海岛纯玩偏好", doneJson.get("cards").get(0).get("items").get(0).get("recommendReason").asText());
        assertEquals("match", doneJson.get("pageLink").get("query").get("sort").asText());

        // 已登录且已设偏好用户：3 条追问分别为对比前两条、按预算再筛、找第一条线路类似平替
        JsonNode followUps = doneJson.get("followUps");
        assertEquals(3, followUps.size());
        assertTrue(followUps.get(0).asText().contains("对比前两条线路"));
        assertTrue(followUps.get(1).asText().contains("预算控制在"));
        assertTrue(followUps.get(2).asText().contains("平替"));
        verify(recommendationService).recommendForUser(eq(42L), eq("vis-sse-888"), any(RecommendQuery.class));
    }

    @Test
    void stableCardIds_areDeterministicForPackingDraftsItineraryAndReceipts() throws Exception {
        // 1. packing_checklist 相同入参生成完全一致的稳定 id，不同入参生成不同 id
        AiToolContext.init();
        aiTravelTools.generatePackingChecklist("川西", 5, "秋季");
        String packingId1 = AiToolContext.getCards().get(0).getId();
        AiToolContext.clear();

        AiToolContext.init();
        aiTravelTools.generatePackingChecklist("川西", 5, "秋季");
        String packingId2 = AiToolContext.getCards().get(0).getId();
        AiToolContext.clear();

        AiToolContext.init();
        aiTravelTools.generatePackingChecklist("三亚", 5, "夏季");
        String packingId3 = AiToolContext.getCards().get(0).getId();
        AiToolContext.clear();

        assertNotNull(packingId1);
        assertTrue(packingId1.startsWith("packing-"));
        assertEquals(packingId1, packingId2);
        assertNotEquals(packingId1, packingId3);

        // 2. custom_itinerary / order_draft / inquiry_draft 稳定 id
        when(tourMapper.selectByDestinationId(1L)).thenReturn(List.of(sanyaTour));
        when(itineraryMapper.selectByTourId(1L)).thenReturn(List.of());
        when(tourMapper.selectById(1L)).thenReturn(sanyaTour);

        AiToolContext.init();
        aiTravelTools.generateCustomItinerary("三亚", 5, new BigDecimal("6000"), 2, "休闲");
        aiTravelTools.draftOrder(1L, LocalDate.now().plusDays(10).toString(), 2, 0, "爱丽丝", "13800138000", null);
        aiTravelTools.draftInquiry(1L, "三亚", "product", "爱丽丝", "13800138000", null, 2, "5000", "咨询排期");
        List<AiCard> cards = AiToolContext.getCards();
        assertEquals(3, cards.size());
        assertTrue(cards.get(0).getId().startsWith("itinerary-"));
        assertTrue(cards.get(1).getId().startsWith("order-draft-"));
        assertTrue(cards.get(2).getId().startsWith("inquiry-draft-"));
        AiToolContext.clear();

        // 3. order_receipt 与 inquiry_receipt 回执卡稳定 id
        when(userService.getById(42L)).thenReturn(alice);
        AtomicReference<Order> savedOrder = new AtomicReference<>();
        when(orderMapper.insert(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(901L);
            o.setCreateTime(LocalDateTime.now());
            savedOrder.set(o);
            return 1;
        });
        when(orderMapper.selectById(901L)).thenAnswer(inv -> savedOrder.get());

        mockMvc.perform(post("/api/ai/actions/confirm-order")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tourId": 1,
                                  "departureDate": "%s",
                                  "adultCount": 2,
                                  "childCount": 0,
                                  "contactName": "爱丽丝",
                                  "contactPhone": "13800138000"
                                }
                                """.formatted(LocalDate.now().plusDays(12))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.card.id", containsString("order-receipt-")));

        AtomicReference<Inquiry> savedInquiry = new AtomicReference<>();
        when(inquiryMapper.insert(any(Inquiry.class))).thenAnswer(inv -> {
            Inquiry inq = inv.getArgument(0);
            inq.setId(902L);
            inq.setCreateTime(LocalDateTime.now());
            savedInquiry.set(inq);
            return 1;
        });
        when(inquiryMapper.selectById(902L)).thenAnswer(inv -> savedInquiry.get());

        mockMvc.perform(post("/api/ai/actions/confirm-inquiry")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "爱丽丝",
                                  "phone": "13800138000",
                                  "type": "custom",
                                  "destination": "三亚",
                                  "peopleCount": 2,
                                  "content": "想了解三亚定制行程"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.card.id", containsString("inquiry-receipt-")));
    }

    private JsonNode extractDonePayload(String rawSse) throws Exception {
        String[] blocks = rawSse.split("\\r?\\n\\r?\\n");
        for (String block : blocks) {
            String event = null;
            StringBuilder data = new StringBuilder();
            for (String line : block.split("\\r?\\n")) {
                if (line.startsWith("event:")) {
                    event = line.substring(6).trim();
                } else if (line.startsWith("data:")) {
                    if (!data.isEmpty()) {
                        data.append('\n');
                    }
                    data.append(line.substring(5).trim());
                }
            }
            if ("done".equals(event)) {
                return objectMapper.readTree(data.toString());
            }
        }
        throw new AssertionError("Missing SSE done event in: " + rawSse);
    }
}
