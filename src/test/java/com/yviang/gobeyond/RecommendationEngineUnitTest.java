package com.yviang.gobeyond;

import com.yviang.gobeyond.entity.*;
import com.yviang.gobeyond.recommend.dto.*;
import com.yviang.gobeyond.recommend.engine.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 混合推荐算法核心引擎单元测试：
 * 覆盖 CB 6维特征与余弦相似度、Item-CF IUF+Shrinkage 与时间衰减、三档冷启动自适应切换、
 * MMR 多样性与 Top-6 同目的地限流、可解释理由文案红线以及相似线路/目的地召回。
 */
class RecommendationEngineUnitTest {

    private static final List<String> FORBIDDEN_WORDS = List.of("AI", "算法", "大数据", "模型", "协同过滤", "匹配度", "%");

    private TourFeatureExtractor featureExtractor;
    private ImplicitFeedbackProfiler feedbackProfiler;
    private ItemCfEngine itemCfEngine;
    private DiversityReranker diversityReranker;
    private ExplanationGenerator explanationGenerator;
    private HybridRecommender hybridRecommender;

    private List<Destination> destinations;
    private List<Tour> tours;
    private Map<Long, Destination> destMap;
    private Map<Long, List<Tag>> tourTagsMap;
    private Map<Long, List<Tag>> destTagsMap;
    private Map<Long, TourFeatureExtractor.TourFeature> tourFeatures;
    private Map<Long, TourFeatureExtractor.DestinationFeature> destFeatures;
    private Map<Long, Double> popularityScores;
    private Map<Long, Double> featuredScores;

    @BeforeEach
    void setUp() {
        featureExtractor = new TourFeatureExtractor();
        feedbackProfiler = new ImplicitFeedbackProfiler();
        itemCfEngine = new ItemCfEngine();
        diversityReranker = new DiversityReranker(featureExtractor);
        explanationGenerator = new ExplanationGenerator();
        hybridRecommender = new HybridRecommender(
                featureExtractor, feedbackProfiler, itemCfEngine, diversityReranker, explanationGenerator
        );

        Destination sanya = buildDest(1L, "三亚", "海南省", "三亚市", "2999", "11月-次年4月", "5天4晚", "4.8");
        Destination jiuzhai = buildDest(3L, "九寨沟", "四川省", "阿坝州", "3899", "9月-11月", "4天3晚", "4.9");
        Destination tibet = buildDest(6L, "西藏", "西藏自治区", "拉萨市", "5699", "5月-10月", "8天7晚", "4.9");
        Destination kanas = buildDest(8L, "新疆喀纳斯", "新疆维吾尔自治区", "阿勒泰地区", "4999", "6月-10月", "6天5晚", "4.9");
        Destination wuzhen = buildDest(9L, "江南乌镇", "浙江省", "嘉兴市", "1599", "3月-5月、9月-11月", "3天2晚", "4.7");
        Destination chuanxi = buildDest(10L, "川西稻城亚丁", "四川省", "甘孜州", "4399", "5月-6月、9月-10月", "6天5晚", "4.9");

        destinations = List.of(sanya, jiuzhai, tibet, kanas, wuzhen, chuanxi);
        destMap = new LinkedHashMap<>();
        for (Destination d : destinations) {
            destMap.put(d.getId(), d);
        }

        Tour t1 = buildTour(1L, 1L, "三亚", "三亚亚龙湾蔚蓝海岛5日纯玩游", "3299", 5, 12, "4.9", 412, 1, 1);
        Tour t3 = buildTour(3L, 3L, "九寨沟", "九寨沟黄龙童话彩林4日摄影游", "3899", 4, 10, "4.9", 518, 3, 1);
        Tour t5 = buildTour(5L, 1L, "三亚", "三亚亲子赶海浮潜6日度假营", "4599", 6, 16, "4.9", 334, 5, 1);
        Tour t8 = buildTour(8L, 8L, "新疆喀纳斯", "新疆喀纳斯禾木金秋秘境6日深度游", "5299", 6, 6, "4.9", 388, 8, 1);
        Tour t9 = buildTour(9L, 9L, "江南乌镇", "江南乌镇西塘水乡3日亲子人文游", "1699", 3, 12, "4.8", 492, 9, 1);
        Tour t10 = buildTour(10L, 10L, "川西稻城亚丁", "川西稻城亚丁三神山6日户外轻徒步", "4499", 6, 8, "4.9", 421, 10, 1);
        Tour t11 = buildTour(11L, 6L, "西藏", "西藏拉萨布达拉宫纳木错8日朝圣游", "5899", 8, 10, "4.9", 263, 11, 1);
        Tour t14 = buildTour(14L, 10L, "川西稻城亚丁", "川西四姑娘山双桥沟4日周末轻徒步", "2199", 4, 10, "4.9", 319, 14, 1);
        Tour tSoldOut = buildTour(99L, 10L, "川西稻城亚丁", "售罄测试线路", "2999", 5, 8, "4.9", 999, 1, 2);

        tours = List.of(t1, t3, t5, t8, t9, t10, t11, t14, tSoldOut);

        destTagsMap = Map.of(
                1L, tags("海滩", "度假", "热带"),
                3L, tags("自然", "湖泊", "秋天"),
                6L, tags("高原", "雪山", "宗教", "文化"),
                8L, tags("湖泊", "秋天", "森林", "自然"),
                9L, tags("水乡", "古镇", "文化"),
                10L, tags("雪山", "高原", "自然", "湖泊")
        );
        tourTagsMap = Map.of(
                1L, tags("纯玩团", "海岛度假"),
                3L, tags("纯玩团", "摄影游"),
                5L, tags("亲子游", "海岛度假"),
                8L, tags("纯玩团", "深度游", "摄影游"),
                9L, tags("亲子游", "人文古镇"),
                10L, tags("纯玩团", "户外轻徒步", "摄影游"),
                11L, tags("纯玩团", "深度游"),
                14L, tags("纯玩团", "户外轻徒步"),
                99L, tags("纯玩团", "户外轻徒步")
        );

        Map<Long, List<Tour>> toursByDest = new HashMap<>();
        for (Tour t : tours) {
            toursByDest.computeIfAbsent(t.getDestinationId(), k -> new ArrayList<>()).add(t);
        }

        tourFeatures = featureExtractor.extractTourFeatures(tours, destMap, tourTagsMap, destTagsMap);
        destFeatures = featureExtractor.extractDestinationFeatures(destinations, destTagsMap, toursByDest, tourTagsMap);
        popularityScores = featureExtractor.computePopularityScores(tours, tourFeatures);
        featuredScores = featureExtractor.computeFeaturedScores(tours, tourFeatures);
    }

    @Test
    void contentFeatureExtractor_cosineSimilarityAndSeasonalParsing_behaveAccurately() {
        // 1. 同属川西高原徒步的 t10 与 t14 内容相似度应明显高于川西 t10 与热带海岛三亚 t1
        double simChuanxiPair = featureExtractor.computeTourSimilarity(tourFeatures.get(10L), tourFeatures.get(14L));
        double simChuanxiTibet = featureExtractor.computeTourSimilarity(tourFeatures.get(10L), tourFeatures.get(11L));
        double simChuanxiSanya = featureExtractor.computeTourSimilarity(tourFeatures.get(10L), tourFeatures.get(1L));

        assertTrue(simChuanxiPair > simChuanxiTibet, "同目的地川西两条徒步线相似度应高于川西-西藏");
        assertTrue(simChuanxiTibet > simChuanxiSanya, "高原雪山线（川西-西藏）相似度应高于高原-海岛（川西-三亚）");

        // 2. 12 月份季节向量解析：三亚 "11月-次年4月" 在 12 月/1 月应接近 1.0，在 7 月应明显更低
        double sanyaDec = featureExtractor.computeSeasonalScore(tourFeatures.get(1L), 12);
        double sanyaJul = featureExtractor.computeSeasonalScore(tourFeatures.get(1L), 7);
        assertTrue(sanyaDec >= 0.95, "三亚12月应为最佳出游季: " + sanyaDec);
        assertTrue(sanyaDec > sanyaJul + 0.4, "三亚12月当季分应显著高于7月");

        // 九寨沟 "9月-11月" 在 10 月应为满峰，在 2 月应偏低
        double jiuzhaiOct = featureExtractor.computeSeasonalScore(tourFeatures.get(3L), 10);
        double jiuzhaiFeb = featureExtractor.computeSeasonalScore(tourFeatures.get(3L), 2);
        assertTrue(jiuzhaiOct >= 0.95);
        assertTrue(jiuzhaiOct > jiuzhaiFeb + 0.5);

        // 乌镇 "3月-5月、9月-11月" 双季节解析
        double wuzhenApr = featureExtractor.computeSeasonalScore(tourFeatures.get(9L), 4);
        double wuzhenOct = featureExtractor.computeSeasonalScore(tourFeatures.get(9L), 10);
        double wuzhenJan = featureExtractor.computeSeasonalScore(tourFeatures.get(9L), 1);
        assertTrue(wuzhenApr >= 0.95 && wuzhenOct >= 0.95);
        assertTrue(wuzhenApr > wuzhenJan + 0.4);
    }

    @Test
    void itemCfAndTimeDecay_appliesIufShrinkageAndStrictOrderStatusFiltering() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 27, 12, 0);

        // 1. 分层指数时间衰减验证：浏览 14 天(下限 0.05) / 意向 45 天(下限 0.15) / 有效订单 120 天(下限 0.25)
        assertEquals(0.5, ImplicitFeedbackProfiler.timeDecay(
                now.minusDays(14), now, ImplicitFeedbackProfiler.HALF_LIFE_BROWSE_DAYS, ImplicitFeedbackProfiler.DECAY_FLOOR_BROWSE), 0.01);
        assertEquals(0.5, ImplicitFeedbackProfiler.timeDecay(
                now.minusDays(45), now, ImplicitFeedbackProfiler.HALF_LIFE_INTENT_DAYS, ImplicitFeedbackProfiler.DECAY_FLOOR_INTENT), 0.01);
        assertEquals(0.5, ImplicitFeedbackProfiler.timeDecay(
                now.minusDays(120), now, ImplicitFeedbackProfiler.HALF_LIFE_ORDER_DAYS, ImplicitFeedbackProfiler.DECAY_FLOOR_ORDER), 0.01);
        assertEquals(0.05, ImplicitFeedbackProfiler.timeDecay(
                now.minusDays(500), now, ImplicitFeedbackProfiler.HALF_LIFE_BROWSE_DAYS, ImplicitFeedbackProfiler.DECAY_FLOOR_BROWSE), 1e-6);
        assertEquals(0.15, ImplicitFeedbackProfiler.timeDecay(
                now.minusDays(500), now, ImplicitFeedbackProfiler.HALF_LIFE_INTENT_DAYS, ImplicitFeedbackProfiler.DECAY_FLOOR_INTENT), 1e-6);
        assertEquals(0.25, ImplicitFeedbackProfiler.timeDecay(
                now.minusDays(500), now, ImplicitFeedbackProfiler.HALF_LIFE_ORDER_DAYS, ImplicitFeedbackProfiler.DECAY_FLOOR_ORDER), 1e-6);

        // 2. 订单状态严格过滤：status 1/2/3 计入，status 0/4/5 必须被排除
        Order paidOrder = buildOrder(1L, 10L, 1, now.minusDays(5));
        Order cancelledOrder = buildOrder(1L, 1L, 4, now.minusDays(2));
        Order refundedOrder = buildOrder(1L, 5L, 5, now.minusDays(2));
        Order pendingOrder = buildOrder(1L, 9L, 0, now.minusDays(1));

        // 3. 咨询解析 [source=tour_detail id=N]
        Inquiry tourInq = new Inquiry();
        tourInq.setUserId(1L);
        tourInq.setContent("[source=tour_detail id=8]\n咨询喀纳斯小团排期");
        tourInq.setCreateTime(now.minusDays(3));

        Map<String, Map<Long, Double>> matrix = feedbackProfiler.buildGlobalTourInteractionMatrix(
                List.of(paidOrder, cancelledOrder, refundedOrder, pendingOrder),
                List.of(tourInq),
                List.of(),
                List.of(),
                now
        );
        Map<Long, Double> u1 = matrix.get("u:1");
        assertNotNull(u1);
        assertTrue(u1.containsKey(10L), "已付款订单(status=1)必须计入画像");
        assertTrue(u1.containsKey(8L), "咨询[source=tour_detail id=8]必须解析计入画像");
        assertFalse(u1.containsKey(1L), "已取消订单(status=4)严禁计入");
        assertFalse(u1.containsKey(5L), "已退款订单(status=5)严禁计入");
        assertFalse(u1.containsKey(9L), "待付款订单(status=0)不应计入有效订单");

        // 4. Item-CF 硬门控 1：全站有效用户数 < 5 时必须触发熔断（相似度全为 0）
        Map<String, Map<Long, Double>> sparseMatrix = new HashMap<>();
        sparseMatrix.put("u:1", Map.of(10L, 5.0, 11L, 5.0));
        sparseMatrix.put("u:2", Map.of(10L, 4.0, 11L, 4.0));
        sparseMatrix.put("u:3", Map.of(10L, 3.0, 11L, 3.0));
        sparseMatrix.put("u:4", Map.of(10L, 3.0, 9L, 3.0));
        ItemCfEngine.ItemCfModel trippedModel = itemCfEngine.buildModel(sparseMatrix);
        assertFalse(trippedModel.isEnabled(), "有效用户数 < 5 时 Item-CF 必须熔断");
        assertEquals(0.0, trippedModel.similarity(10L, 11L), 1e-9);

        // 5. Item-CF 硬门控 2 & Shrinkage(beta=5)：>= 5 用户时，c_ij=1 必须归零，3 人共现高于 2 人共现
        Map<String, Map<Long, Double>> coMatrix = new HashMap<>(sparseMatrix);
        coMatrix.put("u:5", Map.of(10L, 4.0, 14L, 4.0));
        coMatrix.put("u:6", Map.of(10L, 4.0, 14L, 4.0));

        ItemCfEngine.ItemCfModel model = itemCfEngine.buildModel(coMatrix);
        assertTrue(model.isEnabled(), "有效用户数 >= 5 时 Item-CF 应启用");
        double sim10_11 = model.similarity(10L, 11L); // c = 3, shrinkage = 3/8 = 0.375
        double sim10_14 = model.similarity(10L, 14L); // c = 2, shrinkage = 2/7 ≈ 0.286
        double sim10_9 = model.similarity(10L, 9L);   // c = 1 < 2 -> 硬门控归零
        assertEquals(0.0, sim10_9, 1e-9, "仅 1 人偶然共现(c_ij < 2)必须被硬门控归零");
        assertTrue(sim10_11 > sim10_14 && sim10_14 > 0.0, "Shrinkage(beta=5)下 3 人共现相似度应高于 2 人共现");
    }

    @Test
    void hybridRecommender_threeTierColdStartSwitching_andBookedPenalty() {
        LocalDateTime now = LocalDateTime.now();

        // 构造满足全站 >= 5 有效用户的协同过滤数据，使活跃用户通过 CF 硬门控并有真实共现信号
        List<UserFavorite> allFavs = List.of(
                buildFav(101L, "tour", 10L, now.minusDays(2)),
                buildFav(101L, "tour", 14L, now.minusDays(2)),
                buildFav(101L, "tour", 11L, now.minusDays(2)),
                buildFav(102L, "tour", 10L, now.minusDays(3)),
                buildFav(102L, "tour", 14L, now.minusDays(3)),
                buildFav(102L, "tour", 11L, now.minusDays(3)),
                buildFav(103L, "tour", 10L, now.minusDays(4)),
                buildFav(103L, "tour", 8L, now.minusDays(4)),
                buildFav(103L, "tour", 11L, now.minusDays(4)),
                buildFav(104L, "tour", 10L, now.minusDays(5)),
                buildFav(104L, "tour", 8L, now.minusDays(5)),
                buildFav(104L, "tour", 11L, now.minusDays(5)),
                buildFav(105L, "tour", 1L, now.minusDays(5)),
                buildFav(105L, "tour", 5L, now.minusDays(5))
        );
        Map<String, Map<Long, Double>> globalMatrix = feedbackProfiler.buildGlobalTourInteractionMatrix(
                List.of(), List.of(), allFavs, List.of(), now
        );
        ItemCfEngine.ItemCfModel cfModel = itemCfEngine.buildModel(globalMatrix);
        assertTrue(cfModel.isEnabled(), "5 位活跃用户应启用 Item-CF 模型");

        // 档位 1A：纯冷启动（无登录、无访客历史、无筛选参数）
        RecommendQuery coldQuery = new RecommendQuery();
        coldQuery.setMonth(12);
        coldQuery.setLimit(6);
        ImplicitFeedbackProfiler.UserProfile coldProfile = feedbackProfiler.buildUserProfile(
                null, null, null, coldQuery, List.of(), List.of(), allFavs, List.of(), tourFeatures, destFeatures, now
        );
        PersonalizedRecommendationResponse coldResp = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, coldProfile, coldQuery
        );
        assertEquals("cold_start", coldResp.getStrategy());
        assertFalse(coldResp.isPersonalized());
        assertEquals(6, coldResp.getItems().size());
        // 售罄线路(id=99, status=2) 绝不能出现在推荐结果中
        assertTrue(coldResp.getItems().stream().noneMatch(i -> Long.valueOf(99L).equals(i.getTour().getId())));
        StrategyWeightsVO coldW = coldResp.getItems().get(0).getWeights();
        assertEquals(0.35, coldW.getSeasonal(), 1e-4);
        assertEquals(0.45, coldW.getPopularity(), 1e-4);
        assertEquals(0.20, coldW.getFeatured(), 1e-4);

        // 档位 1B：游客带会话筛选参数（tags=海岛度假）自动升级为会话级 CB 融合
        RecommendQuery sessionQuery = new RecommendQuery();
        sessionQuery.setTags(List.of("海岛度假"));
        sessionQuery.setMonth(12);
        sessionQuery.setLimit(6);
        ImplicitFeedbackProfiler.UserProfile sessionProfile = feedbackProfiler.buildUserProfile(
                null, null, null, sessionQuery, List.of(), List.of(), allFavs, List.of(), tourFeatures, destFeatures, now
        );
        PersonalizedRecommendationResponse sessionResp = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, sessionProfile, sessionQuery
        );
        assertEquals("session_hybrid", sessionResp.getStrategy());
        assertTrue(sessionResp.isPersonalized());
        assertEquals(1L, sessionResp.getItems().get(0).getTour().getId(), "海岛度假筛选下三亚海岛线应排第一");

        // 档位 2：轻度冷启动（仅设置了显式偏好，无行为共现 -> CF 权重 0.15 按比例平滑重分配给 CB 与 Prior，总和恒为 1.0）
        UserTravelPreferencesDTO prefs = new UserTravelPreferencesDTO();
        prefs.setPreferredTags(List.of("水乡", "古镇"));
        prefs.setBudgetLevel("budget");
        prefs.setDaysRange("short");
        ImplicitFeedbackProfiler.UserProfile lightProfile = feedbackProfiler.buildUserProfile(
                200L, null, prefs, new RecommendQuery(), List.of(), List.of(), allFavs, List.of(), tourFeatures, destFeatures, now
        );
        PersonalizedRecommendationResponse lightResp = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, lightProfile, new RecommendQuery()
        );
        assertEquals("light_hybrid", lightResp.getStrategy());
        assertTrue(lightResp.isPersonalized());
        assertEquals(9L, lightResp.getItems().get(0).getTour().getId(), "偏好水乡+古镇+经济型短途时江南乌镇应排第一");
        StrategyWeightsVO lightW = lightResp.getItems().get(0).getWeights();
        assertEquals(0.0, lightW.getCf(), 1e-4);
        assertEquals(0.6470, lightW.getCb(), 1e-4, "无CF共现时 0.15 应按比例平滑重分配给 Content 与 Prior");
        assertEquals(1.0, lightW.getCb() + lightW.getCf() + lightW.getSeasonal() + lightW.getPopularity() + lightW.getFeatured(), 1e-4);

        // 档位 3：活跃用户（有效交互 >= 3 且有 CF 共现，并验证已购线路降权 0.30 及 excludeBooked=true）
        List<Order> userOrders = List.of(buildOrder(300L, 10L, 3, now.minusDays(10)));
        List<UserFavorite> userFavs = new ArrayList<>(allFavs);
        userFavs.add(buildFav(300L, "tour", 14L, now.minusDays(2)));
        userFavs.add(buildFav(300L, "tour", 8L, now.minusDays(1)));

        RecommendQuery activeQuery = new RecommendQuery();
        activeQuery.setLimit(6);
        activeQuery.setMonth(10);
        ImplicitFeedbackProfiler.UserProfile activeProfile = feedbackProfiler.buildUserProfile(
                300L, null, null, activeQuery, userOrders, List.of(), userFavs, List.of(), tourFeatures, destFeatures, now
        );
        PersonalizedRecommendationResponse activeResp = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, activeProfile, activeQuery
        );
        assertEquals("active_hybrid", activeResp.getStrategy());
        assertTrue(activeResp.isPersonalized());
        assertEquals(0.35, activeResp.getItems().get(0).getWeights().getCb(), 1e-4);
        assertEquals(0.40, activeResp.getItems().get(0).getWeights().getCf(), 1e-4);
        assertEquals(11L, activeResp.getItems().get(0).getTour().getId(), "协同共现最强的西藏11号线应排在首位");

        // 已购线路 10 应被施加 0.30 降权系数
        activeResp.getItems().stream()
                .filter(i -> Long.valueOf(10L).equals(i.getTour().getId()))
                .findFirst()
                .ifPresent(item -> assertEquals(HybridRecommender.BOOKED_TOUR_PENALTY, item.getScoreBreakdown().getBookedPenalty(), 1e-4));

        // excludeBooked = true 时已购线路 10 应完全排除
        RecommendQuery excludeBookedQuery = new RecommendQuery();
        excludeBookedQuery.setLimit(6);
        excludeBookedQuery.setMonth(10);
        excludeBookedQuery.setExcludeBooked(true);
        PersonalizedRecommendationResponse excludedResp = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, activeProfile, excludeBookedQuery
        );
        assertTrue(excludedResp.getItems().stream().noneMatch(i -> Long.valueOf(10L).equals(i.getTour().getId())));
    }

    @Test
    void diversityReranker_enforcesTopSixSameDestinationCapAndRelaxesWhenScarce() {
        // 构造 4 条同目的地(dest=10)的高分线路 + 4 条其他目的地稍低分线路
        List<DiversityReranker.RankedCandidate<Long>> candidates = List.of(
                new DiversityReranker.RankedCandidate<>(10L, 10L, 0.96, 10L),
                new DiversityReranker.RankedCandidate<>(14L, 10L, 0.95, 14L),
                new DiversityReranker.RankedCandidate<>(1001L, 10L, 0.94, 1001L),
                new DiversityReranker.RankedCandidate<>(1002L, 10L, 0.93, 1002L),
                new DiversityReranker.RankedCandidate<>(1L, 1L, 0.80, 1L),
                new DiversityReranker.RankedCandidate<>(3L, 3L, 0.79, 3L),
                new DiversityReranker.RankedCandidate<>(8L, 8L, 0.78, 8L),
                new DiversityReranker.RankedCandidate<>(9L, 9L, 0.77, 9L)
        );

        Map<Long, TourFeatureExtractor.TourFeature> extFeatures = new HashMap<>(tourFeatures);
        extFeatures.put(1001L, tourFeatures.get(10L));
        extFeatures.put(1002L, tourFeatures.get(14L));

        List<DiversityReranker.RankedCandidate<Long>> top6 = diversityReranker.rerank(candidates, extFeatures, 6);
        assertEquals(6, top6.size());
        long dest10Count = top6.stream().filter(c -> Long.valueOf(10L).equals(c.getDestinationId())).count();
        assertTrue(dest10Count <= 2, "Top-6 同目的地最多只能出现 2 条，实际: " + dest10Count);

        // 当候选池全部来自同一目的地时，自动放宽硬约束仍能返回足够条数
        List<DiversityReranker.RankedCandidate<Long>> singleDestPool = List.of(
                new DiversityReranker.RankedCandidate<>(10L, 10L, 0.96, 10L),
                new DiversityReranker.RankedCandidate<>(14L, 10L, 0.95, 14L),
                new DiversityReranker.RankedCandidate<>(1001L, 10L, 0.94, 1001L),
                new DiversityReranker.RankedCandidate<>(1002L, 10L, 0.93, 1002L)
        );
        List<DiversityReranker.RankedCandidate<Long>> relaxed = diversityReranker.rerank(singleDestPool, extFeatures, 4);
        assertEquals(4, relaxed.size(), "候选目的地不足时应自动放宽限流返回全部 4 条");
    }

    @Test
    void explanationGeneratorAndSimilarEndpoints_respectEditorialToneLengthAndSelfExclusion() {
        // 1. 季节主导 -> reasonTone 必须为 "accent"，且 <= 18 字、不含禁词
        ScoreBreakdownVO seasonalBreakdown = ScoreBreakdownVO.builder()
                .contentScore(0.1).cfScore(0.0).seasonalScore(1.0).popularityScore(0.3).featuredScore(0.2)
                .bookedPenalty(1.0).finalScore(0.75).build();
        StrategyWeightsVO seasonalWeights = StrategyWeightsVO.builder()
                .cb(0.0).cf(0.0).seasonal(0.60).popularity(0.25).featured(0.15).build();

        ExplanationGenerator.ExplanationResult seasonalExp = explanationGenerator.explainHybridTour(
                tourFeatures.get(1L),
                feedbackProfiler.buildUserProfile(null, null, null, null, List.of(), List.of(), List.of(), List.of(),
                        tourFeatures, destFeatures, LocalDateTime.now()),
                null, null, seasonalBreakdown, seasonalWeights, 12
        );
        assertEquals("accent", seasonalExp.getReasonTone());
        assertEditorialQuality(seasonalExp.getReasonText(), seasonalExp.getReasons(), seasonalExp.getMatchTags());

        // 2. CF 收藏锚点主导 -> reasonTone 必须为 "brand"，包含收藏目的地自然表达
        ScoreBreakdownVO cfBreakdown = ScoreBreakdownVO.builder()
                .contentScore(0.4).cfScore(0.92).seasonalScore(0.5).popularityScore(0.5).featuredScore(0.0)
                .bookedPenalty(1.0).finalScore(0.70).build();
        StrategyWeightsVO cfWeights = StrategyWeightsVO.builder()
                .cb(0.35).cf(0.40).seasonal(0.15).popularity(0.10).featured(0.0).build();

        ExplanationGenerator.ExplanationResult cfExp = explanationGenerator.explainHybridTour(
                tourFeatures.get(11L),
                feedbackProfiler.buildUserProfile(null, null, null, null, List.of(), List.of(), List.of(), List.of(),
                        tourFeatures, destFeatures, LocalDateTime.now()),
                tourFeatures.get(10L), "favorite", cfBreakdown, cfWeights, 10
        );
        assertEquals("brand", cfExp.getReasonTone());
        assertTrue(cfExp.getReasonText().contains("川西"));
        assertEditorialQuality(cfExp.getReasonText(), cfExp.getReasons(), cfExp.getMatchTags());

        // 3. 相似线路与相似目的地均自动排除自身，且所有文案合规
        List<RecommendedTourVO> similarTours = hybridRecommender.recommendSimilarTours(
                10L, tours, tourFeatures, new ItemCfEngine.ItemCfModel(Map.of()), 10, 3
        );
        assertEquals(3, similarTours.size());
        assertTrue(similarTours.stream().noneMatch(vo -> Long.valueOf(10L).equals(vo.getTour().getId())));
        assertEquals(14L, similarTours.get(0).getTour().getId(), "川西稻城亚丁最相似线路应为川西四姑娘山轻徒步");
        for (RecommendedTourVO vo : similarTours) {
            assertEditorialQuality(vo.getReasonText(), vo.getReasons(), vo.getMatchTags());
        }

        List<RecommendedDestinationVO> similarDests = hybridRecommender.recommendSimilarDestinations(
                10L, destinations, destFeatures, 3
        );
        assertEquals(3, similarDests.size());
        assertTrue(similarDests.stream().noneMatch(vo -> Long.valueOf(10L).equals(vo.getDestination().getId())));
        for (RecommendedDestinationVO vo : similarDests) {
            assertEditorialQuality(vo.getReasonText(), List.of(vo.getReasonText()), vo.getMatchTags());
        }
    }

    private void assertEditorialQuality(String reasonText, List<String> reasons, List<String> matchTags) {
        assertNotNull(reasonText);
        assertFalse(reasonText.isBlank());
        assertTrue(reasonText.length() <= 18, "reasonText 超出 18 字上限: " + reasonText);
        for (String bad : FORBIDDEN_WORDS) {
            assertFalse(reasonText.contains(bad), "reasonText 包含禁用词 [" + bad + "]: " + reasonText);
        }
        assertTrue(reasons.size() <= 3, "reasons 最多 3 条");
        assertTrue(matchTags.size() <= 2, "matchTags 最多 2 个");
    }

    private Destination buildDest(Long id, String name, String province, String city,
                                  String price, String bestTime, String duration, String rating) {
        Destination d = new Destination();
        d.setId(id);
        d.setName(name);
        d.setProvince(province);
        d.setCity(city);
        d.setPrice(new BigDecimal(price));
        d.setBestTime(bestTime);
        d.setDuration(duration);
        d.setRating(new BigDecimal(rating));
        d.setStatus(1);
        d.setIsDeleted(0);
        return d;
    }

    private Tour buildTour(Long id, Long destId, String destName, String title, String price,
                           int days, int maxGroup, String rating, int bookingCount, int sortOrder, int status) {
        Tour t = new Tour();
        t.setId(id);
        t.setDestinationId(destId);
        t.setDestinationName(destName);
        t.setTitle(title);
        t.setPrice(new BigDecimal(price));
        t.setDurationDays(days);
        t.setDuration(days + "天" + Math.max(1, days - 1) + "晚");
        t.setMaxGroupSize(maxGroup);
        t.setRating(new BigDecimal(rating));
        t.setBookingCount(bookingCount);
        t.setReviewCount(bookingCount / 2);
        t.setViewCount(bookingCount * 5);
        t.setSortOrder(sortOrder);
        t.setStatus(status);
        t.setIsDeleted(0);
        return t;
    }

    private List<Tag> tags(String... names) {
        List<Tag> list = new ArrayList<>();
        long idx = 1;
        for (String name : names) {
            Tag tag = new Tag();
            tag.setId(idx++);
            tag.setName(name);
            list.add(tag);
        }
        return list;
    }

    private Order buildOrder(Long userId, Long tourId, int status, LocalDateTime createTime) {
        Order o = new Order();
        o.setUserId(userId);
        o.setTourId(tourId);
        o.setStatus(status);
        o.setCreateTime(createTime);
        return o;
    }

    private UserFavorite buildFav(Long userId, String type, Long targetId, LocalDateTime createTime) {
        UserFavorite f = new UserFavorite();
        f.setUserId(userId);
        f.setTargetType(type);
        f.setTargetId(targetId);
        f.setCreateTime(createTime);
        return f;
    }
}
