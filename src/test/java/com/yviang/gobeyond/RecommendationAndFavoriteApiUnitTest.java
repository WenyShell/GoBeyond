package com.yviang.gobeyond;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.common.JwtUtil;
import com.yviang.gobeyond.controller.TourController;
import com.yviang.gobeyond.dto.TourQueryRequest;
import com.yviang.gobeyond.entity.*;
import com.yviang.gobeyond.exception.GlobalExceptionHandler;
import com.yviang.gobeyond.favorite.controller.FavoriteController;
import com.yviang.gobeyond.favorite.impl.FavoriteServiceImpl;
import com.yviang.gobeyond.interceptor.AuthInterceptor;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.mapper.*;
import com.yviang.gobeyond.recommend.controller.RecommendationController;
import com.yviang.gobeyond.recommend.engine.*;
import com.yviang.gobeyond.recommend.impl.RecommendationServiceImpl;
import com.yviang.gobeyond.service.UserService;
import com.yviang.gobeyond.service.impl.TourServiceImpl;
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
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 推荐系统 REST API、鉴权拦截、行为防刷去重、偏好校验、收藏同步及线路匹配排序集成单元测试。
 */
@ExtendWith(MockitoExtension.class)
class RecommendationAndFavoriteApiUnitTest {

    @Mock
    private TourMapper tourMapper;
    @Mock
    private DestinationMapper destinationMapper;
    @Mock
    private TagMapper tagMapper;
    @Mock
    private OrderMapper orderMapper;
    @Mock
    private InquiryMapper inquiryMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private UserBehaviorLogMapper userBehaviorLogMapper;
    @Mock
    private UserFavoriteMapper userFavoriteMapper;
    @Mock
    private UserService userService;

    private MockMvc mockMvc;
    private RecommendationServiceImpl recommendationService;
    private User alice;
    private String aliceToken;
    private Tour sanyaTour;
    private Tour chuanxiTour;
    private Tour wuzhenTour;
    private Destination sanyaDest;
    private Destination chuanxiDest;
    private Destination wuzhenDest;

    @BeforeEach
    void setUp() {
        TourFeatureExtractor featureExtractor = new TourFeatureExtractor();
        ImplicitFeedbackProfiler profiler = new ImplicitFeedbackProfiler();
        ItemCfEngine itemCfEngine = new ItemCfEngine();
        DiversityReranker reranker = new DiversityReranker(featureExtractor);
        ExplanationGenerator explanationGenerator = new ExplanationGenerator();
        HybridRecommender hybridRecommender = new HybridRecommender(
                featureExtractor, profiler, itemCfEngine, reranker, explanationGenerator
        );

        recommendationService = new RecommendationServiceImpl(
                tourMapper, destinationMapper, tagMapper, orderMapper, inquiryMapper,
                userMapper, userBehaviorLogMapper, userFavoriteMapper,
                featureExtractor, profiler, itemCfEngine, hybridRecommender
        );

        FavoriteServiceImpl favoriteService = new FavoriteServiceImpl(
                userFavoriteMapper, userBehaviorLogMapper, tourMapper, destinationMapper, tagMapper, recommendationService
        );

        TourServiceImpl tourService = new TourServiceImpl(tourMapper, tagMapper, recommendationService);
        AuthInterceptor authInterceptor = new AuthInterceptor(userService, new ObjectMapper());

        mockMvc = MockMvcBuilders.standaloneSetup(
                        new RecommendationController(recommendationService),
                        new FavoriteController(favoriteService),
                        new TourController(tourService)
                )
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(authInterceptor)
                .build();

        alice = new User();
        alice.setId(42L);
        alice.setUsername("alice");
        alice.setStatus(1);
        alice.setRole(0);
        aliceToken = JwtUtil.generateToken(42L, "alice");

        sanyaDest = buildDest(1L, "三亚", "海南省", "11月-次年4月", "2999");
        chuanxiDest = buildDest(10L, "川西稻城亚丁", "四川省", "5月-6月、9月-10月", "4399");
        wuzhenDest = buildDest(9L, "江南乌镇", "浙江省", "3月-5月、9月-11月", "1599");

        sanyaTour = buildTour(1L, 1L, "三亚", "三亚亚龙湾蔚蓝海岛5日纯玩游", "3299", 5, 12, 412, 1);
        chuanxiTour = buildTour(10L, 10L, "川西稻城亚丁", "川西稻城亚丁三神山6日户外轻徒步", "4499", 6, 8, 421, 2);
        wuzhenTour = buildTour(9L, 9L, "江南乌镇", "江南乌镇西塘水乡3日亲子人文游", "1699", 3, 12, 492, 3);

        lenient().when(tourMapper.selectAllActive()).thenReturn(List.of(sanyaTour, chuanxiTour, wuzhenTour));
        lenient().when(destinationMapper.selectAllActive()).thenReturn(List.of(sanyaDest, chuanxiDest, wuzhenDest));
        lenient().when(tagMapper.selectByTourIds(any())).thenReturn(List.of(
                entityTag(1L, 17L, "海岛度假"),
                entityTag(10L, 27L, "户外轻徒步"),
                entityTag(9L, 29L, "人文古镇")
        ));
        lenient().when(tagMapper.selectByDestinationIds(any())).thenReturn(List.of(
                entityTag(1L, 1L, "海滩"),
                entityTag(10L, 13L, "雪山"),
                entityTag(9L, 18L, "水乡")
        ));
        lenient().when(orderMapper.selectValidOrdersForRecommendation()).thenReturn(Collections.emptyList());
        lenient().when(inquiryMapper.selectUserInquiriesForRecommendation()).thenReturn(Collections.emptyList());
        lenient().when(userFavoriteMapper.selectAllForRecommendation()).thenReturn(Collections.emptyList());
        lenient().when(userBehaviorLogMapper.selectRecentForRecommendation(any())).thenReturn(Collections.emptyList());
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void authInterceptor_enforcesOptionalVsStrictAuthBoundaries() throws Exception {
        // 1. 严格鉴权端点匿名访问必须返回 401
        mockMvc.perform(get("/api/recommendations/preferences")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/recommendations/preferences")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/favorites")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/favorites/toggle")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetType\":\"tour\",\"targetId\":1}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/favorites/sync")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"items\":[]}"))
                .andExpect(status().isUnauthorized());

        // 2. 可选鉴权端点携带无效 Token 时静默降级匿名返回 200，绝不返回 401
        mockMvc.perform(get("/api/recommendations/personalized")
                        .header("Authorization", "Bearer invalid.jwt.token")
                        .param("limit", "3")
                        .param("month", "12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.strategy").value("cold_start"))
                .andExpect(jsonPath("$.data.isPersonalized").value(false))
                .andExpect(jsonPath("$.data.items", hasSize(3)));

        // 3. 相似线路与相似目的地可选鉴权且排除自身
        mockMvc.perform(get("/api/recommendations/similar/10").param("limit", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].tour.id", not(hasItem(10))));

        mockMvc.perform(get("/api/recommendations/similar-destinations/10").param("limit", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].destination.id", not(hasItem(10))));

        // 4. excludeIds 支持“换一组”排除
        mockMvc.perform(get("/api/recommendations/personalized")
                        .param("excludeIds", "1,9")
                        .param("limit", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(1)))
                .andExpect(jsonPath("$.data.items[0].tour.id").value(10));
    }

    @Test
    void recordBehaviorEvent_validatesWhitelist_ignoresBodyUserId_andDeduplicatesView30Min() throws Exception {
        // 1. 非法 actionType 返回 400
        mockMvc.perform(post("/api/recommendations/events")
                        .header("X-Visitor-Id", "vis-abc-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"tour\",\"targetId\":10,\"actionType\":\"hack\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 2. 登录用户上报 view：忽略请求体中伪造的 userId=9999，首次写入成功，30 分钟内重复上报被去重
        when(userService.getById(42L)).thenReturn(alice);
        when(userBehaviorLogMapper.countRecentBehavior(eq(42L), isNull(), eq("tour"), eq(10L), eq("view"), any()))
                .thenReturn(0, 1);
        when(userBehaviorLogMapper.insert(any(UserBehaviorLog.class))).thenReturn(1);

        String payloadWithSpoofedUser = """
                {
                  "userId": 9999,
                  "targetType": "tour",
                  "targetId": 10,
                  "actionType": "view",
                  "sourceScene": "tour_detail",
                  "metadata": {"from": "home"}
                }
                """;

        mockMvc.perform(post("/api/recommendations/events")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadWithSpoofedUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recorded").value(true))
                .andExpect(jsonPath("$.data.deduplicated").value(false));

        ArgumentCaptor<UserBehaviorLog> logCaptor = ArgumentCaptor.forClass(UserBehaviorLog.class);
        verify(userBehaviorLogMapper, times(1)).insert(logCaptor.capture());
        assertEquals(42L, logCaptor.getValue().getUserId(), "必须绑定 Token 真实用户而非伪造 userId");
        assertNull(logCaptor.getValue().getVisitorId());

        // 30 分钟内第二次上报同一 view -> 跳过落库并标记 deduplicated=true
        mockMvc.perform(post("/api/recommendations/events")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadWithSpoofedUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recorded").value(false))
                .andExpect(jsonPath("$.data.deduplicated").value(true));

        verify(userBehaviorLogMapper, times(1)).insert(any());
    }

    @Test
    void preferencesApi_validatesLimits_savesAndSupportsClearing() throws Exception {
        when(userService.getById(42L)).thenReturn(alice);
        AtomicReference<String> storedPrefJson = new AtomicReference<>(null);
        when(userMapper.selectById(42L)).thenAnswer(inv -> {
            User u = new User();
            u.setId(42L);
            u.setUsername("alice");
            u.setStatus(1);
            u.setPreferences(storedPrefJson.get());
            return u;
        });
        when(userMapper.updatePreferences(eq(42L), any())).thenAnswer(inv -> {
            storedPrefJson.set(inv.getArgument(1));
            return 1;
        });

        // 1. 超过 3 个标签返回 400
        mockMvc.perform(put("/api/recommendations/preferences")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferredTags\":[\"雪山\",\"海滩\",\"古镇\",\"湖泊\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 2. 非法预算档位返回 400
        mockMvc.perform(put("/api/recommendations/preferences")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"budgetLevel\":\"ultra_vip\"}"))
                .andExpect(status().isBadRequest());

        // 3. 合法偏好保存成功并返回 profileSummary
        mockMvc.perform(put("/api/recommendations/preferences")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "preferredTags": ["雪山", "户外轻徒步"],
                                  "budgetLevel": "comfort",
                                  "daysRange": "medium",
                                  "travelStyles": ["纯玩团"],
                                  "preferredSeasons": ["autumn"]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.preferences.preferredTags", hasSize(2)))
                .andExpect(jsonPath("$.data.preferences.budgetLevel").value("comfort"))
                .andExpect(jsonPath("$.data.preferences.updatedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.profileSummary.hasExplicitPreferences").value(true))
                .andExpect(jsonPath("$.data.profileSummary.mode").value("light"));
        assertNotNull(storedPrefJson.get());

        // 4. 传空对象允许清空偏好（user.preferences 置 NULL）
        mockMvc.perform(put("/api/recommendations/preferences")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.profileSummary.hasExplicitPreferences").value(false));
        assertNull(storedPrefJson.get(), "清空偏好后数据库列应写入 NULL");
    }

    @Test
    void favoritesApi_toggleRecordsBehaviorAndSyncIsIdempotent() throws Exception {
        when(userService.getById(42L)).thenReturn(alice);
        when(tourMapper.selectById(10L)).thenReturn(chuanxiTour);
        when(tourMapper.selectByIds(any())).thenAnswer(inv -> {
            List<Long> ids = inv.getArgument(0);
            return ids.stream().filter(id -> id == 10L).map(id -> chuanxiTour).toList();
        });
        when(destinationMapper.selectByIds(any())).thenAnswer(inv -> {
            List<Long> ids = inv.getArgument(0);
            return ids.stream().filter(id -> id == 1L).map(id -> sanyaDest).toList();
        });

        // 模拟内存收藏集合验证幂等切换与同步
        Map<String, UserFavorite> favStore = new LinkedHashMap<>();
        when(userFavoriteMapper.selectByUserAndTarget(eq(42L), anyString(), anyLong()))
                .thenAnswer(inv -> favStore.get(inv.getArgument(1) + "#" + inv.getArgument(2)));
        when(userFavoriteMapper.insertIgnore(any(UserFavorite.class))).thenAnswer(inv -> {
            UserFavorite f = inv.getArgument(0);
            String key = f.getTargetType() + "#" + f.getTargetId();
            if (favStore.containsKey(key)) {
                return 0;
            }
            favStore.put(key, f);
            return 1;
        });
        when(userFavoriteMapper.deleteByUserAndTarget(eq(42L), anyString(), anyLong())).thenAnswer(inv -> {
            String key = inv.getArgument(1) + "#" + inv.getArgument(2);
            return favStore.remove(key) != null ? 1 : 0;
        });
        when(userFavoriteMapper.countByUserId(42L)).thenAnswer(inv -> favStore.size());
        when(userFavoriteMapper.selectByUserId(eq(42L), any())).thenAnswer(inv -> new ArrayList<>(favStore.values()));

        // 1. 首次 toggle -> 收藏成功 + 写 favorite 行为日志
        mockMvc.perform(post("/api/favorites/toggle")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"tour\",\"targetId\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.favorited").value(true))
                .andExpect(jsonPath("$.data.count").value(1));

        // 2. 再次 toggle -> 取消收藏 + 写 unfavorite 行为日志
        mockMvc.perform(post("/api/favorites/toggle")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"tour\",\"targetId\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.favorited").value(false))
                .andExpect(jsonPath("$.data.count").value(0));

        // 3. 批量 sync（包含重复项与不存在的脏 ID=999）-> 幂等合并并返回全量数据
        String syncBody = """
                {
                  "items": [
                    {"targetType": "tour", "targetId": 10},
                    {"targetType": "tour", "targetId": 10},
                    {"targetType": "destination", "targetId": 1},
                    {"targetType": "tour", "targetId": 999}
                  ]
                }
                """;
        mockMvc.perform(post("/api/favorites/sync")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(syncBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tourIds", contains(10)))
                .andExpect(jsonPath("$.data.destinationIds", contains(1)))
                .andExpect(jsonPath("$.data.tours[0].title").value("川西稻城亚丁三神山6日户外轻徒步"))
                .andExpect(jsonPath("$.data.destinations[0].name").value("三亚"));

        // 重复执行一次完全相同的 sync -> 不重复写入行为日志，收藏集合保持不变
        mockMvc.perform(post("/api/favorites/sync")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(syncBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tourIds", hasSize(1)))
                .andExpect(jsonPath("$.data.destinationIds", hasSize(1)));

        // 总计行为日志应为：toggle on(1) + toggle off(1) + sync 新插入2条(2) = 4 条
        verify(userBehaviorLogMapper, times(4)).insert(any(UserBehaviorLog.class));
    }

    @Test
    void toursRecommendedAndSortByMatch_attachReasonAndMatchTagsWithPaginationCompatibility() throws Exception {
        when(userService.getById(42L)).thenReturn(alice);
        when(userMapper.selectById(42L)).thenReturn(alice);

        // 1. GET /api/tours/recommended 委托混合推荐引擎并附带 recommendReason / matchTags
        mockMvc.perform(get("/api/tours/recommended")
                        .header("Authorization", "Bearer " + aliceToken)
                        .param("limit", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].recommendReason").isNotEmpty())
                .andExpect(jsonPath("$.data[0].matchTags").isArray());

        // 2. GET /api/tours?sort=match 兼容分页并返回 recommendReason / matchTags
        when(tourMapper.countActiveTours(any(TourQueryRequest.class))).thenReturn(3L);
        when(tourMapper.queryActiveTours(any(TourQueryRequest.class)))
                .thenReturn(List.of(sanyaTour, chuanxiTour, wuzhenTour));

        mockMvc.perform(get("/api/tours")
                        .header("X-Visitor-Id", "vis-match-1")
                        .param("sort", "match")
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.data.list", hasSize(2)))
                .andExpect(jsonPath("$.data.list[0].recommendReason").isNotEmpty());
    }

    private Destination buildDest(Long id, String name, String province, String bestTime, String price) {
        Destination d = new Destination();
        d.setId(id);
        d.setName(name);
        d.setProvince(province);
        d.setBestTime(bestTime);
        d.setPrice(new BigDecimal(price));
        d.setDuration("5天4晚");
        d.setRating(new BigDecimal("4.8"));
        d.setStatus(1);
        d.setIsDeleted(0);
        return d;
    }

    private Tour buildTour(Long id, Long destId, String destName, String title, String price,
                           int days, int maxGroup, int bookingCount, int sortOrder) {
        Tour t = new Tour();
        t.setId(id);
        t.setDestinationId(destId);
        t.setDestinationName(destName);
        t.setTitle(title);
        t.setPrice(new BigDecimal(price));
        t.setDurationDays(days);
        t.setDuration(days + "天" + (days - 1) + "晚");
        t.setMaxGroupSize(maxGroup);
        t.setRating(new BigDecimal("4.9"));
        t.setBookingCount(bookingCount);
        t.setReviewCount(bookingCount / 2);
        t.setViewCount(bookingCount * 4);
        t.setSortOrder(sortOrder);
        t.setStatus(1);
        t.setIsDeleted(0);
        return t;
    }

    private EntityTag entityTag(Long targetId, Long tagId, String name) {
        EntityTag et = new EntityTag();
        et.setTargetId(targetId);
        et.setId(tagId);
        et.setName(name);
        et.setType("tour");
        et.setCreateTime(LocalDateTime.now());
        return et;
    }
}
