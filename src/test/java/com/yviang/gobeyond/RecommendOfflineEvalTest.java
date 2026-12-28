package com.yviang.gobeyond;

import com.yviang.gobeyond.entity.*;
import com.yviang.gobeyond.recommend.dto.*;
import com.yviang.gobeyond.recommend.engine.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GoBeyond 推荐算法内核 7 维纯内存 JUnit 5 离线评测套件。
 *
 * <p>内嵌与 {@code database/} 真实种子完全对齐的 10 目的地 / 14 线路 / 29 标签 / {@code wyx12345} 时序交互数据，
 * 以及 6 类合成用户画像（高原风光党、海岛亲子党、低预算短途党、文化深度游、纯冷启动新用户、偏好切换+取消单用户），
 * 不依赖外部 MySQL 与网络，自动执行以下 7 维定量硬门禁并打印实测汇总：</p>
 * <ol>
 *   <li>Top-K 相关性与命中率（Precision@4 / Recall@4 / NDCG@4 / MRR / 相对静态热门基线增益 + wyx12345 时序滚动留一）；</li>
 *   <li>类内多样性 ILD@4、分场景 MMR lambda 与 Top-6 同目的地限流约束；</li>
 *   <li>目录覆盖率、相似目的地防热门霸榜（10 查 Top-3：Coverage >= 8/10、maxFreq <= 5、Gini <= 0.35）与脏字段免疫；</li>
 *   <li>冷启动分层、Item-CF 硬门控、分层时间衰减下限、偏好切换敏感度、取消/退款单非正反馈与已购同线降权正向画像验证；</li>
 *   <li>换一组连续多轮 excludeIds 严格去重、特征空间/得分零漂移与全排除确定性降级；</li>
 *   <li>极端脏数据边界（空标签、全同价、null/0 字段、空池、单条候选、下架/售罄/软删商品）零异常、零 NaN/Infinity、零下架泄漏；</li>
 *   <li>纯内存推理耗时门禁（14 线真实规模与 200 线合成压测，预热后统计 Avg / P95 耗时）。</li>
 * </ol>
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RecommendOfflineEvalTest {

    private static final LocalDateTime REF_NOW = LocalDateTime.of(2026, 12, 27, 12, 0);
    private static final long WYX_USER_ID = 1001L;

    private TourFeatureExtractor featureExtractor;
    private ImplicitFeedbackProfiler feedbackProfiler;
    private ItemCfEngine itemCfEngine;
    private DiversityReranker diversityReranker;
    private ExplanationGenerator explanationGenerator;
    private HybridRecommender hybridRecommender;

    private List<Destination> destinations;
    private List<Tour> tours;
    private Map<Long, Destination> destMap;
    private Map<Long, List<Tag>> destTagsMap;
    private Map<Long, List<Tag>> tourTagsMap;
    private Map<Long, List<Tour>> toursByDest;
    private Map<Long, TourFeatureExtractor.TourFeature> tourFeatures;
    private Map<Long, TourFeatureExtractor.DestinationFeature> destFeatures;
    private Map<Long, Double> popularityScores;
    private Map<Long, Double> featuredScores;

    private List<com.yviang.gobeyond.entity.Order> wyxOrders;
    private List<Inquiry> wyxInquiries;
    private List<UserFavorite> wyxFavorites;
    private List<UserFavorite> peerFavorites;
    private List<UserFavorite> allFavorites;
    private List<UserBehaviorLog> wyxBehaviors;
    private List<UserBehaviorLog> peerBehaviors;
    private List<UserBehaviorLog> allBehaviors;
    private ItemCfEngine.ItemCfModel cfModel;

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
        initRealSeedCatalogAndInteractions();
    }

    // =========================================================================
    // 维度 1：Top-K 相关性与命中率 + wyx12345 时序滚动留一验证
    // =========================================================================
    @Test
    @Order(1)
    @DisplayName("维度1: Top-4 相关性/命中率相对静态热门基线增益 & wyx12345 时序滚动留一")
    void dim1_topKRelevanceAndTemporalLeaveOneOut() {
        List<EvalPersona> personalizedPersonas = buildFivePersonalizedPersonas();

        // 静态热门基线：仅按 booking_count 降序取 Top-4
        List<Long> staticPopularTop4 = tours.stream()
                .sorted(Comparator.comparingInt((Tour t) -> t.getBookingCount() == null ? 0 : t.getBookingCount()).reversed()
                        .thenComparing(Tour::getId))
                .limit(4)
                .map(Tour::getId)
                .toList();

        double sumP = 0, sumR = 0, sumNdcg = 0, sumMrr = 0;
        double baseP = 0, baseR = 0, baseNdcg = 0, baseMrr = 0;

        System.out.println("\n================ [维度 1] Top-4 相关性与静态热门基线对比 ================");
        for (EvalPersona p : personalizedPersonas) {
            RecommendQuery query = new RecommendQuery();
            query.setLimit(4);
            query.setMonth(p.month);
            PersonalizedRecommendationResponse resp = hybridRecommender.recommendPersonalized(
                    tours, tourFeatures, popularityScores, featuredScores, cfModel, p.profile, query
            );
            List<Long> recs = resp.getItems().stream().map(v -> v.getTour().getId()).toList();
            assertEquals(4, recs.size(), "每个画像应返回完整 4 条推荐");
            assertAllValidFinite(resp);

            double p4 = precisionAtK(recs, p.groundTruth, 4);
            double r4 = recallAtK(recs, p.groundTruth, 4);
            double n4 = ndcgAtK(recs, p.groundTruth, 4);
            double mrr = computeMrr(recs, p.groundTruth);
            sumP += p4; sumR += r4; sumNdcg += n4; sumMrr += mrr;

            baseP += precisionAtK(staticPopularTop4, p.groundTruth, 4);
            baseR += recallAtK(staticPopularTop4, p.groundTruth, 4);
            baseNdcg += ndcgAtK(staticPopularTop4, p.groundTruth, 4);
            baseMrr += computeMrr(staticPopularTop4, p.groundTruth);

            System.out.printf("  画像[%s] strategy=%s recs=%s gt=%s | P@4=%.4f R@4=%.4f NDCG@4=%.4f MRR=%.4f%n",
                    p.name, resp.getStrategy(), recs, p.groundTruth, p4, r4, n4, mrr);
        }

        int n = personalizedPersonas.size();
        double avgP = sumP / n, avgR = sumR / n, avgNdcg = sumNdcg / n, avgMrr = sumMrr / n;
        double avgBaseP = baseP / n, avgBaseR = baseR / n, avgBaseNdcg = baseNdcg / n, avgBaseMrr = baseMrr / n;

        System.out.printf("  [汇总] 推荐引擎: P@4=%.4f, R@4=%.4f, NDCG@4=%.4f, MRR=%.4f%n", avgP, avgR, avgNdcg, avgMrr);
        System.out.printf("  [基线] 静态热门: P@4=%.4f, R@4=%.4f, NDCG@4=%.4f, MRR=%.4f | NDCG@4 绝对增益=+%.4f (相对+%.1f%%)%n",
                avgBaseP, avgBaseR, avgBaseNdcg, avgBaseMrr,
                avgNdcg - avgBaseNdcg, (avgNdcg - avgBaseNdcg) / Math.max(1e-9, avgBaseNdcg) * 100.0);

        assertTrue(avgP >= 0.80, "宏平均 Precision@4 应 >= 0.80，实际=" + avgP);
        assertTrue(avgR >= 0.75, "宏平均 Recall@4 应 >= 0.75，实际=" + avgR);
        assertTrue(avgNdcg >= 0.85, "宏平均 NDCG@4 应 >= 0.85，实际=" + avgNdcg);
        assertTrue(avgMrr >= 0.90, "宏平均 MRR 应 >= 0.90，实际=" + avgMrr);
        assertTrue(avgNdcg - avgBaseNdcg >= 0.35, "相对静态热门基线 NDCG@4 增益应 >= +0.35");

        // 真实单用户 wyx12345 时序滚动留一验证（严格时间切分，零未来信息泄漏）
        record RollingStep(String label, LocalDateTime cutoff, int month, Set<Long> nextTargets) {}
        List<RollingStep> rollingSteps = List.of(
                new RollingStep("T1(2026-09-05 -> 预测喀纳斯8)", LocalDateTime.of(2026, 9, 5, 0, 0), 9, Set.of(8L)),
                new RollingStep("T2(2026-10-08 -> 预测九寨沟3)", LocalDateTime.of(2026, 10, 8, 0, 0), 10, Set.of(3L)),
                new RollingStep("T3(2026-11-20 -> 预测丽江6)", LocalDateTime.of(2026, 11, 20, 0, 0), 11, Set.of(6L)),
                new RollingStep("T4(2026-12-10 -> 预测三亚1)", LocalDateTime.of(2026, 12, 10, 0, 0), 12, Set.of(1L)),
                new RollingStep("T5(2026-12-21 -> 预测川西14/西藏11/丽江13)", LocalDateTime.of(2026, 12, 21, 0, 0), 12, Set.of(14L, 11L, 13L))
        );

        int hitsAt4 = 0;
        int hitsAt6 = 0;
        double sumLooMrr = 0.0;
        System.out.println("  --- wyx12345 真实时序滚动留一验证 ---");
        for (RollingStep step : rollingSteps) {
            List<com.yviang.gobeyond.entity.Order> histOrders = wyxOrders.stream()
                    .filter(o -> o.getCreateTime().isBefore(step.cutoff)).toList();
            List<Inquiry> histInquiries = wyxInquiries.stream()
                    .filter(i -> i.getCreateTime().isBefore(step.cutoff)).toList();
            List<UserFavorite> histFavs = new ArrayList<>(peerFavorites);
            wyxFavorites.stream().filter(f -> f.getCreateTime().isBefore(step.cutoff)).forEach(histFavs::add);
            List<UserBehaviorLog> histLogs = new ArrayList<>(peerBehaviors);
            wyxBehaviors.stream().filter(b -> b.getCreateTime().isBefore(step.cutoff)).forEach(histLogs::add);

            Map<String, Map<Long, Double>> stepMatrix = feedbackProfiler.buildGlobalTourInteractionMatrix(
                    histOrders, histInquiries, histFavs, histLogs, step.cutoff
            );
            ItemCfEngine.ItemCfModel stepCf = itemCfEngine.buildModel(stepMatrix);
            ImplicitFeedbackProfiler.UserProfile stepProfile = feedbackProfiler.buildUserProfile(
                    WYX_USER_ID, null, null, null, histOrders, histInquiries, histFavs, histLogs,
                    tourFeatures, destFeatures, step.cutoff
            );

            RecommendQuery stepQuery = new RecommendQuery();
            stepQuery.setLimit(6);
            stepQuery.setMonth(step.month);
            stepQuery.setExcludeBooked(true); // 预测下一条未购线路
            PersonalizedRecommendationResponse resp = hybridRecommender.recommendPersonalized(
                    tours, tourFeatures, popularityScores, featuredScores, stepCf, stepProfile, stepQuery
            );
            List<Long> top6 = resp.getItems().stream().map(v -> v.getTour().getId()).toList();
            boolean hit4 = top6.subList(0, Math.min(4, top6.size())).stream().anyMatch(step.nextTargets::contains);
            boolean hit6 = top6.stream().anyMatch(step.nextTargets::contains);
            double stepMrr = computeMrr(top6, step.nextTargets);
            if (hit4) hitsAt4++;
            if (hit6) hitsAt6++;
            sumLooMrr += stepMrr;
            System.out.printf("    %s | strategy=%s top6=%s | Hit@4=%s Hit@6=%s MRR=%.4f%n",
                    step.label, resp.getStrategy(), top6, hit4, hit6, stepMrr);
        }

        double looHit4 = (double) hitsAt4 / rollingSteps.size();
        double looHit6 = (double) hitsAt6 / rollingSteps.size();
        double looMrr = sumLooMrr / rollingSteps.size();
        System.out.printf("  [wyx12345 留一汇总] Hit@4=%.2f (%d/%d), Hit@6=%.2f (%d/%d), MRR=%.4f%n",
                looHit4, hitsAt4, rollingSteps.size(), looHit6, hitsAt6, rollingSteps.size(), looMrr);
        assertTrue(looHit6 >= 0.60, "wyx12345 时序留一 Hit@6 应 >= 0.60，实际=" + looHit6);
        assertTrue(looMrr >= 0.40, "wyx12345 时序留一 MRR 应 >= 0.40，实际=" + looMrr);
    }

    // =========================================================================
    // 维度 2：类内多样性 ILD@4、分场景 MMR lambda 与同目的地限流约束校验
    // =========================================================================
    @Test
    @Order(2)
    @DisplayName("维度2: 类内多样性 ILD@4、分场景 MMR lambda、尺度对齐与 Top-6 同目的地限流")
    void dim2_intraListDiversityAndDestinationCap() {
        List<EvalPersona> allSixPersonas = buildAllSixPersonas();
        double sumIld4 = 0.0;

        System.out.println("\n================ [维度 2] 多样性 ILD@4 与同目的地限流 ================");
        for (EvalPersona p : allSixPersonas) {
            RecommendQuery q4 = new RecommendQuery();
            q4.setLimit(4);
            q4.setMonth(p.month);
            PersonalizedRecommendationResponse resp4 = hybridRecommender.recommendPersonalized(
                    tours, tourFeatures, popularityScores, featuredScores, cfModel, p.profile, q4
            );
            List<Long> top4Ids = resp4.getItems().stream().map(v -> v.getTour().getId()).toList();
            double ild4 = computeIld(top4Ids, tourFeatures);
            sumIld4 += ild4;

            // 同时校验 Top-6 同目的地硬限流 <= 2
            RecommendQuery q6 = new RecommendQuery();
            q6.setLimit(6);
            q6.setMonth(p.month);
            PersonalizedRecommendationResponse resp6 = hybridRecommender.recommendPersonalized(
                    tours, tourFeatures, popularityScores, featuredScores, cfModel, p.profile, q6
            );
            Map<Long, Long> destCounts = resp6.getItems().stream()
                    .collect(Collectors.groupingBy(v -> v.getTour().getDestinationId(), Collectors.counting()));
            long maxSameDest = destCounts.values().stream().mapToLong(Long::longValue).max().orElse(0L);
            assertTrue(maxSameDest <= DiversityReranker.MAX_PER_DESTINATION_IN_TOP,
                    "画像[" + p.name + "] Top-6 同目的地数超出 2 条上限: " + destCounts);

            double expectedLambda = hybridRecommender.resolveMmrLambda(resp4.getStrategy(), q4);
            System.out.printf("  画像[%s] strategy=%s lambda=%.2f ILD@4=%.4f Top6MaxSameDest=%d%n",
                    p.name, resp4.getStrategy(), expectedLambda, ild4, maxSameDest);
            assertTrue(ild4 >= 0.35, "单画像 ILD@4 应 >= 0.35，实际=" + ild4);
        }

        double avgIld4 = sumIld4 / allSixPersonas.size();
        System.out.printf("  [汇总] 6 类画像平均 ILD@4=%.4f (门禁 >= 0.45)%n", avgIld4);
        assertTrue(avgIld4 >= 0.45, "6 类画像平均 ILD@4 应 >= 0.45，实际=" + avgIld4);

        // 验证分场景 lambda 严格对齐规范：个性化首页 0.75、冷启动/换一组 0.62、相似线路 0.85
        RecommendQuery homeQ = new RecommendQuery();
        homeQ.setScene("home");
        assertEquals(0.75, hybridRecommender.resolveMmrLambda("active_hybrid", homeQ), 1e-6);
        assertEquals(0.62, hybridRecommender.resolveMmrLambda("cold_start", homeQ), 1e-6);

        RecommendQuery refreshQ = new RecommendQuery();
        refreshQ.setExcludeIds(Set.of(1L, 3L));
        assertEquals(0.62, hybridRecommender.resolveMmrLambda("active_hybrid", refreshQ), 1e-6);
        assertEquals(0.85, DiversityReranker.LAMBDA_SIMILAR_TOUR, 1e-6);

        // 验证 MMR Min-Max 尺度对齐在全相等分值下不除零、不产生 NaN，并仍按多样性稳定选出不同目的地
        List<DiversityReranker.RankedCandidate<Long>> flatScorePool = tours.stream()
                .map(t -> new DiversityReranker.RankedCandidate<>(t.getId(), t.getDestinationId(), 0.7777, t.getId()))
                .toList();
        List<DiversityReranker.RankedCandidate<Long>> flatReranked = diversityReranker.rerank(
                flatScorePool, tourFeatures, 4, DiversityReranker.LAMBDA_EXPLORE_REFRESH, 2
        );
        assertEquals(4, flatReranked.size());
        assertEquals(4, flatReranked.stream().map(DiversityReranker.RankedCandidate::getTourId).distinct().count());
    }

    // =========================================================================
    // 维度 3：目录覆盖率、相似目的地防霸榜与脏字段免疫
    // =========================================================================
    @Test
    @Order(3)
    @DisplayName("维度3: 目录覆盖率、10目的地相似Top-3防霸榜(Coverage>=8/10, MaxFreq<=5, Gini<=0.35)与脏字段免疫")
    void dim3_catalogCoverageAndSimilarDestinationDebias() {
        // 1. 6 类画像 Top-4 并集目录覆盖率
        Set<Long> coveredTours = new HashSet<>();
        for (EvalPersona p : buildAllSixPersonas()) {
            RecommendQuery q = new RecommendQuery();
            q.setLimit(4);
            q.setMonth(p.month);
            PersonalizedRecommendationResponse resp = hybridRecommender.recommendPersonalized(
                    tours, tourFeatures, popularityScores, featuredScores, cfModel, p.profile, q
            );
            resp.getItems().forEach(item -> coveredTours.add(item.getTour().getId()));
        }
        double catalogCoverage = (double) coveredTours.size() / tours.size();

        // 2. 全量 10 个目的地查 Top-3 相似目的地防霸榜定量检验
        Map<Long, Integer> destAppearance = new LinkedHashMap<>();
        for (Destination d : destinations) {
            destAppearance.put(d.getId(), 0);
        }

        System.out.println("\n================ [维度 3] 目录覆盖率与相似目的地防霸榜 ================");
        for (Destination d : destinations) {
            List<RecommendedDestinationVO> simDests = hybridRecommender.recommendSimilarDestinations(
                    d.getId(), destinations, destFeatures, 3
            );
            assertEquals(3, simDests.size(), "目的地 " + d.getName() + " 应返回 3 条相似目的地");
            assertTrue(simDests.stream().noneMatch(v -> d.getId().equals(v.getDestination().getId())),
                    "相似目的地必须严格排除自身");
            assertEquals(3, simDests.stream().map(v -> v.getDestination().getId()).distinct().count(),
                    "相似目的地 Top-3 不得包含重复项");
            for (RecommendedDestinationVO vo : simDests) {
                assertTrue(Double.isFinite(vo.getMatchScore()) && vo.getMatchScore() >= 0.0 && vo.getMatchScore() <= 1.0);
                destAppearance.merge(vo.getDestination().getId(), 1, Integer::sum);
            }
            String top3 = simDests.stream()
                    .map(v -> v.getDestination().getId() + ":" + v.getDestination().getName() + "(" + v.getMatchScore() + ")")
                    .collect(Collectors.joining(", "));
            System.out.printf("  目的地[%2d %-6s] Top-3 -> %s%n", d.getId(), d.getName(), top3);
        }

        long uniqueDestCovered = destAppearance.values().stream().filter(c -> c > 0).count();
        int maxDestFreq = destAppearance.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        double gini = computeGini(new ArrayList<>(destAppearance.values()));

        // 3. 验证高频泛标签阻尼与去 +1 底座（“纯玩团” df=11/14 > 0.65）
        double purePlayWeight = tourFeatures.get(1L).getTagTfIdf().getOrDefault("纯玩团", 0.0);
        double tropicalWeight = tourFeatures.get(1L).getTagTfIdf().getOrDefault("热带", 0.0);
        double tagWeightRatio = tropicalWeight / Math.max(1e-9, purePlayWeight);

        System.out.printf("  [汇总] 6画像 Top-4 线路目录覆盖率=%d/14 (%.1f%%)%n", coveredTours.size(), catalogCoverage * 100.0);
        System.out.printf("  [汇总] 相似目的地10查Top-3: 覆盖=%d/10 (门禁>=8), 最高频次=%d (门禁<=5), Gini=%.4f (门禁<=0.35), 分布=%s%n",
                uniqueDestCovered, maxDestFreq, gini, destAppearance);
        System.out.printf("  [汇总] 高频泛标签阻尼: 纯玩团=%.4f vs 热带=%.4f (区分倍率=%.2fx)%n",
                purePlayWeight, tropicalWeight, tagWeightRatio);

        assertTrue(coveredTours.size() >= 10, "6 类画像 Top-4 目录覆盖线路应 >= 10/14，实际=" + coveredTours.size());
        assertTrue(uniqueDestCovered >= 8, "相似目的地去重覆盖数应 >= 8/10，实际=" + uniqueDestCovered);
        assertTrue(maxDestFreq <= 5, "单一目的地最高出现次数应 <= 5，实际=" + maxDestFreq);
        assertTrue(gini <= 0.35, "相似目的地频次分布 Gini 系数应 <= 0.35，实际=" + gini);
        assertTrue(tagWeightRatio >= 15.0, "去 +1 底座 + 0.25 阻尼后稀有标签相对纯玩团权重比应 >= 15x，实际=" + tagWeightRatio);

        // 4. 脏数据免疫验证：恶意篡改全量 tour.view_count 与 destination.view_count，热度先验与相似目的地排序必须完全不变
        List<Tour> mutatedTours = tours.stream().map(t -> {
            Tour copy = copyTour(t);
            copy.setViewCount(t.getId() == 11L ? 999999 : 0);
            return copy;
        }).toList();
        List<Destination> mutatedDests = destinations.stream().map(d -> {
            Destination copy = copyDest(d);
            copy.setViewCount(d.getId() <= 6L ? 999999 : 0);
            return copy;
        }).toList();
        Map<Long, Double> popMutated = featureExtractor.computePopularityScores(mutatedTours, tourFeatures);
        assertEquals(popularityScores, popMutated, "热度先验必须彻底免疫 tour.view_count 脏数据");

        Map<Long, TourFeatureExtractor.DestinationFeature> destFeatMutated =
                featureExtractor.extractDestinationFeatures(mutatedDests, destTagsMap, toursByDest, tourTagsMap);
        for (Destination d : destinations) {
            List<Long> origIds = hybridRecommender.recommendSimilarDestinations(d.getId(), destinations, destFeatures, 3)
                    .stream().map(v -> v.getDestination().getId()).toList();
            List<Long> mutIds = hybridRecommender.recommendSimilarDestinations(d.getId(), mutatedDests, destFeatMutated, 3)
                    .stream().map(v -> v.getDestination().getId()).toList();
            assertEquals(origIds, mutIds, "相似目的地排序必须彻底免疫 destination.view_count 脏数据");
        }
    }

    // =========================================================================
    // 维度 4：冷启动分层、CF 熔断、偏好切换、取消单非正反馈与已购同线降权验证
    // =========================================================================
    @Test
    @Order(4)
    @DisplayName("维度4: 冷启动分层、CF硬门控、偏好切换、取消/退款单非正反馈与已购同线降权+相似正向增益")
    void dim4_coldStartPreferenceShiftCancelledFilterAndBookedPenalty() {
        System.out.println("\n================ [维度 4] 冷启动、CF门控、偏好切换与反馈纯净度 ================");

        // 1. 纯冷启动新用户 -> cold_start + lambda=0.62
        RecommendQuery coldQ = new RecommendQuery();
        coldQ.setLimit(4);
        coldQ.setMonth(12);
        ImplicitFeedbackProfiler.UserProfile coldProfile = feedbackProfiler.buildUserProfile(
                null, null, null, coldQ, List.of(), List.of(), allFavorites, allBehaviors,
                tourFeatures, destFeatures, REF_NOW
        );
        PersonalizedRecommendationResponse coldResp = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, coldProfile, coldQ
        );
        assertEquals("cold_start", coldResp.getStrategy());
        assertFalse(coldResp.isPersonalized());
        assertEquals(0.62, hybridRecommender.resolveMmrLambda(coldResp.getStrategy(), coldQ), 1e-6);

        // 2. Item-CF 硬门控验证：全站仅 4 名有效用户时 CF 必须熔断，且有效权重和恒为 1.0000（无分数断崖）
        Map<String, Map<Long, Double>> only4Users = new HashMap<>();
        only4Users.put("u:1", Map.of(10L, 5.0, 14L, 5.0, 11L, 5.0));
        only4Users.put("u:2", Map.of(10L, 4.0, 14L, 4.0, 11L, 4.0));
        only4Users.put("u:3", Map.of(10L, 4.0, 8L, 4.0, 11L, 4.0));
        only4Users.put("u:4", Map.of(10L, 3.0, 3L, 3.0, 11L, 3.0));
        ItemCfEngine.ItemCfModel gatedCfModel = itemCfEngine.buildModel(only4Users);
        assertFalse(gatedCfModel.isEnabled(), "有效用户数=4 (<5) 时 Item-CF 必须熔断");

        ImplicitFeedbackProfiler.UserProfile activeWyx = feedbackProfiler.buildUserProfile(
                WYX_USER_ID, null, null, null, wyxOrders, wyxInquiries, allFavorites, allBehaviors,
                tourFeatures, destFeatures, REF_NOW
        );
        PersonalizedRecommendationResponse gatedResp = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, gatedCfModel, activeWyx, coldQ
        );
        for (RecommendedTourVO item : gatedResp.getItems()) {
            assertEquals(0.0, item.getScoreBreakdown().getCfScore(), 1e-6, "CF 熔断后 cfScore 必须为 0");
            assertWeightSumIsOne(item.getWeights());
        }
        // 即便 CF 启用，若某条候选无共现(cfScore==0)，也必须自动重分配权重且权重和为 1.0
        PersonalizedRecommendationResponse activeResp = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, activeWyx, coldQ
        );
        assertEquals("active_hybrid", activeResp.getStrategy());
        for (RecommendedTourVO item : activeResp.getItems()) {
            assertWeightSumIsOne(item.getWeights());
        }

        // 3. 分层时间衰减半衰期与衰减下限严格验证
        assertEquals(0.5, ImplicitFeedbackProfiler.timeDecayForAction(REF_NOW.minusDays(14), REF_NOW, "view"), 0.005);
        assertEquals(0.05, ImplicitFeedbackProfiler.timeDecayForAction(REF_NOW.minusDays(400), REF_NOW, "view"), 1e-6);
        assertEquals(0.5, ImplicitFeedbackProfiler.timeDecayForAction(REF_NOW.minusDays(45), REF_NOW, "favorite"), 0.005);
        assertEquals(0.15, ImplicitFeedbackProfiler.timeDecayForAction(REF_NOW.minusDays(400), REF_NOW, "consult"), 1e-6);
        assertEquals(0.5, ImplicitFeedbackProfiler.timeDecayForAction(REF_NOW.minusDays(120), REF_NOW, "order"), 0.005);
        assertEquals(0.25, ImplicitFeedbackProfiler.timeDecayForAction(REF_NOW.minusDays(800), REF_NOW, "order"), 1e-6);

        // 4. 偏好切换敏感度验证：60 天前旧浏览海岛，近 1 天转向川西雪山徒步与喀纳斯 -> Top-4 迅速切换至高原摄影/徒步
        List<UserBehaviorLog> shiftedLogs = List.of(
                buildLog(3001L, null, "tour", 1L, "view", REF_NOW.minusDays(60)),
                buildLog(3001L, null, "tour", 5L, "view", REF_NOW.minusDays(58)),
                buildLog(3001L, null, "tour", 10L, "compare", REF_NOW.minusDays(1)),
                buildLog(3001L, null, "tour", 14L, "compare", REF_NOW.minusDays(1))
        );
        List<UserFavorite> shiftedFavs = List.of(
                buildFav(3001L, "tour", 8L, REF_NOW.minusDays(1))
        );
        ImplicitFeedbackProfiler.UserProfile shiftedProfile = feedbackProfiler.buildUserProfile(
                3001L, null, null, null, List.of(), List.of(), shiftedFavs, shiftedLogs,
                tourFeatures, destFeatures, REF_NOW
        );
        RecommendQuery shiftQ = new RecommendQuery();
        shiftQ.setLimit(4);
        shiftQ.setMonth(10);
        PersonalizedRecommendationResponse shiftResp = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, shiftedProfile, shiftQ
        );
        List<Long> shiftedTop4 = shiftResp.getItems().stream().map(v -> v.getTour().getId()).toList();
        Set<Long> plateauSet = Set.of(3L, 8L, 10L, 11L, 14L);
        long plateauHits = shiftedTop4.stream().filter(plateauSet::contains).count();
        System.out.printf("  偏好切换用户 Top-4=%s (高原主题命中=%d/4)%n", shiftedTop4, plateauHits);
        assertTrue(plateauHits >= 3, "近期偏好切换至高原后，Top-4 至少应命中 3 条高原线路，实际=" + shiftedTop4);

        // 5. 取消(status=4)与退款(status=5)订单绝不产生任何正向反馈（与空订单基线完全一致）
        ImplicitFeedbackProfiler.UserProfile cleanBaseProfile = feedbackProfiler.buildUserProfile(
                3002L, null, null, null, List.of(), List.of(), List.of(), List.of(),
                tourFeatures, destFeatures, REF_NOW
        );
        List<com.yviang.gobeyond.entity.Order> cancelledAndRefunded = List.of(
                buildOrder(3002L, 1L, 4, REF_NOW.minusDays(1)),
                buildOrder(3002L, 5L, 5, REF_NOW.minusDays(1)),
                buildOrder(3002L, 9L, 0, REF_NOW.minusDays(1))
        );
        ImplicitFeedbackProfiler.UserProfile withBadOrdersProfile = feedbackProfiler.buildUserProfile(
                3002L, null, null, null, cancelledAndRefunded, List.of(), List.of(), List.of(),
                tourFeatures, destFeatures, REF_NOW
        );
        assertEquals(0, withBadOrdersProfile.getEffectiveInteractionCount(), "取消/退款/待付款单不得计入有效交互");
        assertTrue(withBadOrdersProfile.getTourInteractionWeights().isEmpty(), "取消/退款单不得产生线路权重");
        assertTrue(withBadOrdersProfile.getBookedTourIds().isEmpty(), "取消/退款单不得进入已购集合");
        assertEquals(cleanBaseProfile.getTagVector(), withBadOrdersProfile.getTagVector(), "取消/退款单不得污染用户标签向量");

        // 6. 已购同线输出阶段降权(0.30) + 同时保留对相似主题线路的正向画像增益
        ImplicitFeedbackProfiler.UserProfile bookedTour10Profile = feedbackProfiler.buildUserProfile(
                3003L, null, null, null,
                List.of(buildOrder(3003L, 10L, 3, REF_NOW.minusDays(5))),
                List.of(), List.of(), List.of(),
                tourFeatures, destFeatures, REF_NOW
        );
        RecommendQuery fullListQ = new RecommendQuery();
        fullListQ.setLimit(14);
        fullListQ.setMonth(10);
        PersonalizedRecommendationResponse bookedResp = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, bookedTour10Profile, fullListQ
        );
        RecommendedTourVO tour10Vo = bookedResp.getItems().stream()
                .filter(v -> Long.valueOf(10L).equals(v.getTour().getId())).findFirst().orElseThrow();
        RecommendedTourVO tour14Vo = bookedResp.getItems().stream()
                .filter(v -> Long.valueOf(14L).equals(v.getTour().getId())).findFirst().orElseThrow();
        RecommendedTourVO tour1Vo = bookedResp.getItems().stream()
                .filter(v -> Long.valueOf(1L).equals(v.getTour().getId())).findFirst().orElseThrow();

        int rank10 = indexOfTour(bookedResp.getItems(), 10L);
        int rank14 = indexOfTour(bookedResp.getItems(), 14L);
        System.out.printf("  已购川西10号后: rank(10)=%d (penalty=%.2f, final=%.4f), rank(相似川西14)=%d (cb=%.4f, final=%.4f), 非相似三亚1(cb=%.4f)%n",
                rank10, tour10Vo.getScoreBreakdown().getBookedPenalty(), tour10Vo.getScoreBreakdown().getFinalScore(),
                rank14, tour14Vo.getScoreBreakdown().getContentScore(), tour14Vo.getScoreBreakdown().getFinalScore(),
                tour1Vo.getScoreBreakdown().getContentScore());

        assertEquals(HybridRecommender.BOOKED_TOUR_PENALTY, tour10Vo.getScoreBreakdown().getBookedPenalty(), 1e-6);
        assertTrue(rank14 < rank10, "已购同线 10 应降权排在相似未购线 14 之后");
        assertTrue(tour14Vo.getScoreBreakdown().getContentScore() > tour1Vo.getScoreBreakdown().getContentScore() + 0.30,
                "有效订单 10 必须保留对相似高原徒步线 14 的显著正向画像增益");
    }

    // =========================================================================
    // 维度 5：换一组连续多轮 excludeIds 严格去重、特征空间零漂移与全排除确定性降级
    // =========================================================================
    @Test
    @Order(5)
    @DisplayName("维度5: 换一组连续多轮去重、排除CF最高项后得分零漂移、全排除确定性降级")
    void dim5_refreshPaginationZeroDriftAndAllExcludedFallback() {
        ImplicitFeedbackProfiler.UserProfile wyxProfile = feedbackProfiler.buildUserProfile(
                WYX_USER_ID, null, null, null, wyxOrders, wyxInquiries, allFavorites, allBehaviors,
                tourFeatures, destFeatures, REF_NOW
        );

        System.out.println("\n================ [维度 5] 换一组防漂移与全排除降级 ================");

        // 1. 先获取无 excludeIds 的全量基准得分，找到 cfScore 最高（=1.0）的线路与另一条对照线路
        RecommendQuery fullQ = new RecommendQuery();
        fullQ.setLimit(14);
        fullQ.setMonth(12);
        PersonalizedRecommendationResponse baselineFull = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, wyxProfile, fullQ
        );
        RecommendedTourVO maxCfItem = baselineFull.getItems().stream()
                .max(Comparator.comparingDouble(v -> v.getScoreBreakdown().getCfScore())).orElseThrow();
        RecommendedTourVO probeItem = baselineFull.getItems().stream()
                .filter(v -> !v.getTour().getId().equals(maxCfItem.getTour().getId())
                        && v.getScoreBreakdown().getCfScore() > 0.0)
                .findFirst().orElseThrow();

        // 排除 cfScore 最高的线路后，对照线路的 cfScore / contentScore / finalScore / strategy 必须 0 漂移
        RecommendQuery excludeMaxCfQ = new RecommendQuery();
        excludeMaxCfQ.setLimit(14);
        excludeMaxCfQ.setMonth(12);
        excludeMaxCfQ.setExcludeIds(Set.of(maxCfItem.getTour().getId()));
        PersonalizedRecommendationResponse afterExcludeMaxCf = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, wyxProfile, excludeMaxCfQ
        );
        RecommendedTourVO probeAfter = afterExcludeMaxCf.getItems().stream()
                .filter(v -> v.getTour().getId().equals(probeItem.getTour().getId())).findFirst().orElseThrow();

        System.out.printf("  零漂移验证(排除最高CF线路 %d): 对照线路 %d cf=%.4f->%.4f, cb=%.4f->%.4f, final=%.4f->%.4f%n",
                maxCfItem.getTour().getId(), probeItem.getTour().getId(),
                probeItem.getScoreBreakdown().getCfScore(), probeAfter.getScoreBreakdown().getCfScore(),
                probeItem.getScoreBreakdown().getContentScore(), probeAfter.getScoreBreakdown().getContentScore(),
                probeItem.getScoreBreakdown().getFinalScore(), probeAfter.getScoreBreakdown().getFinalScore());

        assertEquals(baselineFull.getStrategy(), afterExcludeMaxCf.getStrategy(), "换一组不得引起策略档位漂移");
        assertEquals(probeItem.getScoreBreakdown().getCfScore(), probeAfter.getScoreBreakdown().getCfScore(), 1e-6,
                "排除最高 CF 线路后其余候选 cfScore 必须零漂移");
        assertEquals(probeItem.getScoreBreakdown().getContentScore(), probeAfter.getScoreBreakdown().getContentScore(), 1e-6);
        assertEquals(probeItem.getScoreBreakdown().getFinalScore(), probeAfter.getScoreBreakdown().getFinalScore(), 1e-6);

        // 2. 连续 4 轮换一组（4 + 4 + 4 + 2 = 14），严格去重且完整覆盖 14 条在售线路
        Set<Long> seenAcrossRounds = new LinkedHashSet<>();
        for (int round = 1; round <= 4; round++) {
            RecommendQuery q = new RecommendQuery();
            q.setLimit(4);
            q.setMonth(12);
            q.setExcludeIds(new HashSet<>(seenAcrossRounds));
            PersonalizedRecommendationResponse resp = hybridRecommender.recommendPersonalized(
                    tours, tourFeatures, popularityScores, featuredScores, cfModel, wyxProfile, q
            );
            List<Long> roundIds = resp.getItems().stream().map(v -> v.getTour().getId()).toList();
            System.out.printf("  换一组第 %d 轮 -> %s%n", round, roundIds);
            int expectedSize = round < 4 ? 4 : 2;
            assertEquals(expectedSize, roundIds.size());
            for (Long id : roundIds) {
                assertFalse(seenAcrossRounds.contains(id), "换一组第 " + round + " 轮出现重复线路: " + id);
                seenAcrossRounds.add(id);
            }
        }
        assertEquals(14, seenAcrossRounds.size(), "4 轮换一组应完整不重复覆盖全部 14 条在售线路");

        // 3. 第 5 轮（excludeIds 覆盖全部 14 条）：确定性降级，不抛异常、无重复、两次调用结果完全一致
        RecommendQuery allExcludedQ = new RecommendQuery();
        allExcludedQ.setLimit(4);
        allExcludedQ.setMonth(12);
        allExcludedQ.setExcludeIds(new HashSet<>(seenAcrossRounds));

        PersonalizedRecommendationResponse fallback1 = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, wyxProfile, allExcludedQ
        );
        PersonalizedRecommendationResponse fallback2 = hybridRecommender.recommendPersonalized(
                tours, tourFeatures, popularityScores, featuredScores, cfModel, wyxProfile, allExcludedQ
        );
        List<Long> fbIds1 = fallback1.getItems().stream().map(v -> v.getTour().getId()).toList();
        List<Long> fbIds2 = fallback2.getItems().stream().map(v -> v.getTour().getId()).toList();
        System.out.printf("  全排除确定性降级 -> %s%n", fbIds1);

        assertEquals(4, fbIds1.size(), "全排除降级应返回完整 4 条结果");
        assertEquals(4, new HashSet<>(fbIds1).size(), "全排除降级不得包含重复项");
        assertEquals(fbIds1, fbIds2, "全排除降级排序必须 100% 确定性可复现");
    }

    // =========================================================================
    // 维度 6：极端脏数据边界零异常、零 NaN/Infinity、零下架泄漏
    // =========================================================================
    @Test
    @Order(6)
    @DisplayName("维度6: 极端脏数据边界(空标签/全同价/null字段/空池/单条/下架售罄)零异常、零NaN、零泄漏")
    void dim6_extremeDirtyDataBoundaries() {
        System.out.println("\n================ [维度 6] 极端脏数据与边界防护 ================");

        // 1. 构造含空标签、全同价/0价/null价、null评分/0评分、null预订量、下架(0)/售罄(2)/软删(isDeleted=1)的脏数据池
        Destination dirtyDest1 = new Destination();
        dirtyDest1.setId(901L);
        dirtyDest1.setName("空字段目的地");
        dirtyDest1.setPrice(BigDecimal.ZERO);
        dirtyDest1.setRating(BigDecimal.ZERO);
        dirtyDest1.setStatus(1);
        dirtyDest1.setIsDeleted(0);

        Destination offlineDest = new Destination();
        offlineDest.setId(902L);
        offlineDest.setName("下架目的地");
        offlineDest.setStatus(0);
        offlineDest.setIsDeleted(0);

        Tour dirtyT1 = new Tour();
        dirtyT1.setId(9001L);
        dirtyT1.setDestinationId(901L);
        dirtyT1.setTitle("全空字段正常上架线");
        dirtyT1.setPrice(new BigDecimal("3000"));
        dirtyT1.setStatus(1);
        dirtyT1.setIsDeleted(0);

        Tour dirtyT2 = new Tour();
        dirtyT2.setId(9002L);
        dirtyT2.setDestinationId(901L);
        dirtyT2.setTitle("同价零评分空标签线");
        dirtyT2.setPrice(new BigDecimal("3000"));
        dirtyT2.setRating(BigDecimal.ZERO);
        dirtyT2.setBookingCount(0);
        dirtyT2.setReviewCount(0);
        dirtyT2.setStatus(1);
        dirtyT2.setIsDeleted(0);

        Tour dirtyT3 = new Tour();
        dirtyT3.setId(9003L);
        dirtyT3.setDestinationId(null);
        dirtyT3.setTitle("空价格空目的地线");
        dirtyT3.setPrice(null);
        dirtyT3.setRating(null);
        dirtyT3.setStatus(1);
        dirtyT3.setIsDeleted(0);

        Tour offlineTour = new Tour();
        offlineTour.setId(9004L);
        offlineTour.setDestinationId(901L);
        offlineTour.setTitle("下架线路");
        offlineTour.setPrice(new BigDecimal("3000"));
        offlineTour.setBookingCount(99999);
        offlineTour.setStatus(0);
        offlineTour.setIsDeleted(0);

        Tour soldOutTour = new Tour();
        soldOutTour.setId(9005L);
        soldOutTour.setDestinationId(901L);
        soldOutTour.setTitle("售罄线路");
        soldOutTour.setPrice(new BigDecimal("3000"));
        soldOutTour.setBookingCount(99999);
        soldOutTour.setStatus(2);
        soldOutTour.setIsDeleted(0);

        Tour deletedTour = new Tour();
        deletedTour.setId(9006L);
        deletedTour.setDestinationId(901L);
        deletedTour.setTitle("软删线路");
        deletedTour.setPrice(new BigDecimal("3000"));
        deletedTour.setBookingCount(99999);
        deletedTour.setStatus(1);
        deletedTour.setIsDeleted(1);

        List<Tour> dirtyPool = List.of(dirtyT1, dirtyT2, dirtyT3, offlineTour, soldOutTour, deletedTour);
        Map<Long, Destination> dMap = Map.of(901L, dirtyDest1, 902L, offlineDest);

        Map<Long, TourFeatureExtractor.TourFeature> dTourFeatures =
                featureExtractor.extractTourFeatures(dirtyPool, dMap, Collections.emptyMap(), Collections.emptyMap());
        Map<Long, TourFeatureExtractor.DestinationFeature> dDestFeatures =
                featureExtractor.extractDestinationFeatures(
                        List.of(dirtyDest1, offlineDest), Collections.emptyMap(), Map.of(901L, dirtyPool), Collections.emptyMap()
                );
        Map<Long, Double> dPop = featureExtractor.computePopularityScores(dirtyPool, dTourFeatures);
        Map<Long, Double> dFeat = featureExtractor.computeFeaturedScores(dirtyPool, dTourFeatures);

        // 校验特征无 NaN/Infinity
        for (TourFeatureExtractor.TourFeature tf : dTourFeatures.values()) {
            assertTrue(Double.isFinite(tf.getLogPrice()) && Double.isFinite(tf.getBayesianRating())
                    && Double.isFinite(tf.getQualityScore()));
        }

        ImplicitFeedbackProfiler.UserProfile dirtyUser = feedbackProfiler.buildUserProfile(
                99L, null, null, null, List.of(), List.of(), List.of(), List.of(),
                dTourFeatures, dDestFeatures, REF_NOW
        );
        RecommendQuery q = new RecommendQuery();
        q.setLimit(6);
        PersonalizedRecommendationResponse dirtyResp = hybridRecommender.recommendPersonalized(
                dirtyPool, dTourFeatures, dPop, dFeat, new ItemCfEngine.ItemCfModel(Map.of()), dirtyUser, q
        );
        assertAllValidFinite(dirtyResp);
        assertEquals(3, dirtyResp.getItems().size(), "仅应返回 3 条有效上架线路");
        Set<Long> forbiddenIds = Set.of(9004L, 9005L, 9006L);
        assertTrue(dirtyResp.getItems().stream().noneMatch(v -> forbiddenIds.contains(v.getTour().getId())),
                "严禁泄漏下架(0)/售罄(2)/软删(1)线路");

        // 2. 空候选池零异常
        PersonalizedRecommendationResponse emptyResp = hybridRecommender.recommendPersonalized(
                Collections.emptyList(), Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap(),
                new ItemCfEngine.ItemCfModel(Map.of()), dirtyUser, q
        );
        assertNotNull(emptyResp);
        assertTrue(emptyResp.getItems().isEmpty());

        // 3. 单条/Rank-1 候选池零异常、零 NaN
        List<Tour> singlePool = List.of(dirtyT1);
        Map<Long, TourFeatureExtractor.TourFeature> singleFeat =
                featureExtractor.extractTourFeatures(singlePool, dMap, null, null);
        PersonalizedRecommendationResponse singleResp = hybridRecommender.recommendPersonalized(
                singlePool, singleFeat,
                featureExtractor.computePopularityScores(singlePool, singleFeat),
                featureExtractor.computeFeaturedScores(singlePool, singleFeat),
                new ItemCfEngine.ItemCfModel(Map.of()), dirtyUser, q
        );
        assertEquals(1, singleResp.getItems().size());
        assertAllValidFinite(singleResp);

        // 4. 高斯核零带宽与 NaN 防护
        assertEquals(1.0, TourFeatureExtractor.gaussianKernel(0.0, 0.0), 1e-9);
        assertEquals(0.0, TourFeatureExtractor.gaussianKernel(1.0, 0.0), 1e-9);
        assertEquals(0.0, TourFeatureExtractor.gaussianKernel(Double.NaN, 1.5), 1e-9);
        assertEquals(0.0, TourFeatureExtractor.clamp01(Double.NaN), 1e-9);
        assertEquals(0.0, TourFeatureExtractor.clamp01(Double.POSITIVE_INFINITY), 1e-9);

        // 5. 相似目的地过滤下架目的地
        List<RecommendedDestinationVO> simDirtyDests = hybridRecommender.recommendSimilarDestinations(
                901L, List.of(dirtyDest1, offlineDest), dDestFeatures, 3
        );
        assertTrue(simDirtyDests.isEmpty(), "下架目的地 902 严禁出现在相似目的地结果中");
        System.out.println("  脏数据/空池/单条/下架售罄/零带宽防护全部通过（0 异常, 0 NaN/Infinity, 0 下架泄漏）");
    }

    // =========================================================================
    // 维度 7：纯内存推理耗时门禁（14 线真实规模 + 200 线合成压测）
    // =========================================================================
    @Test
    @Order(7)
    @DisplayName("维度7: 纯内存推理耗时门禁(14线真实规模 Avg<5ms/P95<15ms & 200线合成压测 Avg<50ms/P95<100ms)")
    void dim7_inferenceLatencyBenchmark() {
        System.out.println("\n================ [维度 7] 纯内存推理耗时压测 ================");

        // 1. 14 线真实规模压测（50 次预热 + 200 次正式计时）
        ImplicitFeedbackProfiler.UserProfile wyxProfile = feedbackProfiler.buildUserProfile(
                WYX_USER_ID, null, null, null, wyxOrders, wyxInquiries, allFavorites, allBehaviors,
                tourFeatures, destFeatures, REF_NOW
        );
        RecommendQuery q14 = new RecommendQuery();
        q14.setLimit(6);
        q14.setMonth(12);

        for (int i = 0; i < 50; i++) {
            hybridRecommender.recommendPersonalized(tours, tourFeatures, popularityScores, featuredScores, cfModel, wyxProfile, q14);
        }
        double[] latencies14 = new double[200];
        for (int i = 0; i < latencies14.length; i++) {
            long start = System.nanoTime();
            PersonalizedRecommendationResponse resp = hybridRecommender.recommendPersonalized(
                    tours, tourFeatures, popularityScores, featuredScores, cfModel, wyxProfile, q14
            );
            latencies14[i] = (System.nanoTime() - start) / 1_000_000.0;
            assertEquals(6, resp.getItems().size());
        }
        double avg14 = average(latencies14);
        double p95_14 = percentile(latencies14, 95);
        System.out.printf("  14 线真实规模 (200次): Avg=%.3f ms (门禁<5.0ms), P95=%.3f ms (门禁<15.0ms)%n", avg14, p95_14);
        assertTrue(avg14 < 5.0, "14 线平均推理耗时应 < 5.0ms，实际=" + avg14);
        assertTrue(p95_14 < 15.0, "14 线 P95 推理耗时应 < 15.0ms，实际=" + p95_14);

        // 2. 200 线合成规模压测（30 目的地 + 200 线路 + 60 活跃用户矩阵，20 次预热 + 50 次计时）
        Random rng = new Random(20261227L);
        String[] provinces = {"四川省", "云南省", "海南省", "浙江省", "新疆维吾尔自治区", "湖南省", "广西壮族自治区", "西藏自治区"};
        String[] tagPool = {"海滩", "度假", "山水", "自然", "湖泊", "秋天", "古镇", "古城", "雪山", "高原",
                "文化", "森林", "纯玩团", "亲子游", "蜜月游", "摄影游", "深度游", "户外轻徒步", "海岛度假", "人文古镇"};

        List<Destination> synDests = new ArrayList<>();
        Map<Long, Destination> synDestMap = new HashMap<>();
        Map<Long, List<Tag>> synDestTags = new HashMap<>();
        for (long dId = 1; dId <= 30; dId++) {
            String prov = provinces[(int) (dId % provinces.length)];
            Destination d = buildDest(dId, "合成目的地" + dId, prov, "城市" + dId,
                    String.valueOf(1500 + rng.nextInt(4500)), "4月-10月", (3 + rng.nextInt(6)) + "天", "4.8", 0);
            synDests.add(d);
            synDestMap.put(dId, d);
            synDestTags.put(dId, tags(tagPool[rng.nextInt(12)], tagPool[rng.nextInt(12)], tagPool[rng.nextInt(12)]));
        }

        List<Tour> synTours = new ArrayList<>();
        Map<Long, List<Tag>> synTourTags = new HashMap<>();
        for (long tId = 1; tId <= 200; tId++) {
            long dId = 1 + (tId % 30);
            Tour t = buildTour(tId, dId, "合成目的地" + dId, "合成精品线路" + tId,
                    String.valueOf(1600 + rng.nextInt(4800)), String.valueOf(6800),
                    3 + rng.nextInt(6), 6 + rng.nextInt(14), "4." + (6 + rng.nextInt(4)),
                    80 + rng.nextInt(400), 100 + rng.nextInt(600), (int) tId);
            synTours.add(t);
            synTourTags.put(tId, tags("纯玩团", tagPool[12 + rng.nextInt(8)], tagPool[12 + rng.nextInt(8)]));
        }

        Map<Long, TourFeatureExtractor.TourFeature> synFeatures =
                featureExtractor.extractTourFeatures(synTours, synDestMap, synTourTags, synDestTags);
        Map<Long, TourFeatureExtractor.DestinationFeature> synDestFeatures =
                featureExtractor.extractDestinationFeatures(synDests, synDestTags, Collections.emptyMap(), synTourTags);
        Map<Long, Double> synPop = featureExtractor.computePopularityScores(synTours, synFeatures);
        Map<Long, Double> synFeatured = featureExtractor.computeFeaturedScores(synTours, synFeatures);

        Map<String, Map<Long, Double>> synMatrix = new HashMap<>();
        for (int u = 1; u <= 60; u++) {
            Map<Long, Double> row = new HashMap<>();
            int clusterBase = (u % 10) * 20;
            for (int k = 0; k < 8; k++) {
                long tid = 1 + ((clusterBase + rng.nextInt(25)) % 200);
                row.put(tid, 1.0 + rng.nextDouble() * 5.0);
            }
            synMatrix.put("u:" + u, row);
        }
        ItemCfEngine.ItemCfModel synCf = itemCfEngine.buildModel(synMatrix);

        List<UserFavorite> benchFavs = List.of(
                buildFav(5001L, "tour", 1L, REF_NOW.minusDays(2)),
                buildFav(5001L, "tour", 2L, REF_NOW.minusDays(2)),
                buildFav(5001L, "tour", 5L, REF_NOW.minusDays(1))
        );
        ImplicitFeedbackProfiler.UserProfile benchProfile = feedbackProfiler.buildUserProfile(
                5001L, null, null, null, List.of(), List.of(), benchFavs, List.of(),
                synFeatures, synDestFeatures, REF_NOW
        );
        RecommendQuery q200 = new RecommendQuery();
        q200.setLimit(6);
        q200.setMonth(10);

        for (int i = 0; i < 20; i++) {
            hybridRecommender.recommendPersonalized(synTours, synFeatures, synPop, synFeatured, synCf, benchProfile, q200);
        }
        double[] latencies200 = new double[50];
        for (int i = 0; i < latencies200.length; i++) {
            long start = System.nanoTime();
            PersonalizedRecommendationResponse resp = hybridRecommender.recommendPersonalized(
                    synTours, synFeatures, synPop, synFeatured, synCf, benchProfile, q200
            );
            latencies200[i] = (System.nanoTime() - start) / 1_000_000.0;
            assertEquals(6, resp.getItems().size());
        }
        double avg200 = average(latencies200);
        double p95_200 = percentile(latencies200, 95);
        System.out.printf("  200 线合成压测 (50次): Avg=%.3f ms (门禁<50.0ms), P95=%.3f ms (门禁<100.0ms)%n", avg200, p95_200);
        assertTrue(avg200 < 50.0, "200 线平均推理耗时应 < 50.0ms，实际=" + avg200);
        assertTrue(p95_200 < 100.0, "200 线 P95 推理耗时应 < 100.0ms，实际=" + p95_200);
    }

    // =========================================================================
    // 6 类合成用户画像构造 + 真实种子数据初始化 + 指标计算工具
    // =========================================================================

    private record EvalPersona(String name, ImplicitFeedbackProfiler.UserProfile profile, Set<Long> groundTruth, int month) {
    }

    private List<EvalPersona> buildFivePersonalizedPersonas() {
        // 1. 高原风光党（偏爱雪山/高原/摄影游，已购 10 号线降权，期望推荐未购高原线 3/8/11/14）
        UserTravelPreferencesDTO p1 = new UserTravelPreferencesDTO();
        p1.setPreferredTags(List.of("雪山", "高原", "摄影游"));
        p1.setBudgetLevel("luxury");
        p1.setDaysRange("medium");
        var prof1 = feedbackProfiler.buildUserProfile(2001L, null, p1, null,
                List.of(buildOrder(2001L, 10L, 3, REF_NOW.minusDays(20))),
                List.of(),
                List.of(buildFav(2001L, "tour", 14L, REF_NOW.minusDays(5)), buildFav(2001L, "tour", 8L, REF_NOW.minusDays(3))),
                List.of(), tourFeatures, destFeatures, REF_NOW);

        // 2. 海岛亲子党（偏爱海滩/海岛度假/亲子游）
        UserTravelPreferencesDTO p2 = new UserTravelPreferencesDTO();
        p2.setPreferredTags(List.of("海滩", "海岛度假", "亲子游"));
        p2.setBudgetLevel("comfort");
        p2.setDaysRange("medium");
        var prof2 = feedbackProfiler.buildUserProfile(2002L, null, p2, null,
                List.of(), List.of(),
                List.of(buildFav(2002L, "tour", 1L, REF_NOW.minusDays(4)), buildFav(2002L, "tour", 5L, REF_NOW.minusDays(2))),
                List.of(buildLog(2002L, null, "tour", 12L, "view", REF_NOW.minusDays(1))),
                tourFeatures, destFeatures, REF_NOW);

        // 3. 低预算短途党（经济型预算 + 短途 <= 4天）
        UserTravelPreferencesDTO p3 = new UserTravelPreferencesDTO();
        p3.setPreferredTags(List.of("古镇", "水乡", "自由行"));
        p3.setBudgetLevel("budget");
        p3.setDaysRange("short");
        var prof3 = feedbackProfiler.buildUserProfile(2003L, null, p3, null,
                List.of(), List.of(),
                List.of(buildFav(2003L, "tour", 9L, REF_NOW.minusDays(3))),
                List.of(buildLog(2003L, null, "tour", 12L, "view", REF_NOW.minusDays(2))),
                tourFeatures, destFeatures, REF_NOW);

        // 4. 文化深度游（古城/人文古镇/文化）
        UserTravelPreferencesDTO p4 = new UserTravelPreferencesDTO();
        p4.setPreferredTags(List.of("古城", "人文古镇", "文化"));
        p4.setBudgetLevel("comfort");
        p4.setDaysRange("medium");
        var prof4 = feedbackProfiler.buildUserProfile(2004L, null, p4, null,
                List.of(), List.of(),
                List.of(buildFav(2004L, "tour", 6L, REF_NOW.minusDays(6)), buildFav(2004L, "tour", 7L, REF_NOW.minusDays(2))),
                List.of(buildLog(2004L, null, "tour", 13L, "compare", REF_NOW.minusDays(1))),
                tourFeatures, destFeatures, REF_NOW);

        // 5. 偏好切换 + 取消/退款单用户（三亚订单已取消/退款 status=4/5 不计正反馈，近期转向高原徒步+喀纳斯）
        var prof5 = feedbackProfiler.buildUserProfile(2005L, null, null, null,
                List.of(buildOrder(2005L, 1L, 4, REF_NOW.minusDays(3)), buildOrder(2005L, 5L, 5, REF_NOW.minusDays(2))),
                List.of(),
                List.of(buildFav(2005L, "tour", 10L, REF_NOW.minusDays(2)), buildFav(2005L, "tour", 8L, REF_NOW.minusDays(1))),
                List.of(buildLog(2005L, null, "tour", 14L, "compare", REF_NOW.minusDays(1))),
                tourFeatures, destFeatures, REF_NOW);

        return List.of(
                new EvalPersona("高原风光党", prof1, Set.of(3L, 8L, 11L, 14L), 10),
                new EvalPersona("海岛亲子党", prof2, Set.of(1L, 5L, 9L, 12L), 12),
                new EvalPersona("低预算短途党", prof3, Set.of(7L, 9L, 12L, 14L), 4),
                new EvalPersona("文化深度游", prof4, Set.of(4L, 6L, 7L, 9L, 13L), 5),
                new EvalPersona("偏好切换+取消单", prof5, Set.of(3L, 8L, 10L, 11L, 14L), 9)
        );
    }

    private List<EvalPersona> buildAllSixPersonas() {
        List<EvalPersona> list = new ArrayList<>(buildFivePersonalizedPersonas());
        // 6. 纯冷启动新用户
        var coldProf = feedbackProfiler.buildUserProfile(
                null, null, null, null, List.of(), List.of(), allFavorites, allBehaviors,
                tourFeatures, destFeatures, REF_NOW
        );
        list.add(new EvalPersona("纯冷启动新用户", coldProf, Set.of(1L, 5L, 7L, 13L), 12));
        return list;
    }

    private void assertAllValidFinite(PersonalizedRecommendationResponse resp) {
        assertNotNull(resp);
        for (RecommendedTourVO item : resp.getItems()) {
            assertTrue(Double.isFinite(item.getMatchScore()) && item.getMatchScore() >= 0.0 && item.getMatchScore() <= 1.0);
            ScoreBreakdownVO b = item.getScoreBreakdown();
            assertNotNull(b);
            assertTrue(Double.isFinite(b.getContentScore()) && Double.isFinite(b.getCfScore())
                    && Double.isFinite(b.getSeasonalScore()) && Double.isFinite(b.getPopularityScore())
                    && Double.isFinite(b.getFeaturedScore()) && Double.isFinite(b.getFinalScore()));
            assertWeightSumIsOne(item.getWeights());
        }
    }

    private void assertWeightSumIsOne(StrategyWeightsVO w) {
        assertNotNull(w);
        double sum = w.getCb() + w.getCf() + w.getSeasonal() + w.getPopularity() + w.getFeatured();
        assertEquals(1.0, sum, 1e-4, "有效策略权重之和必须恒为 1.0，实际=" + sum + " (" + w + ")");
    }

    private int indexOfTour(List<RecommendedTourVO> items, Long tourId) {
        for (int i = 0; i < items.size(); i++) {
            if (tourId.equals(items.get(i).getTour().getId())) {
                return i;
            }
        }
        return -1;
    }

    private double precisionAtK(List<Long> recs, Set<Long> gt, int k) {
        int limit = Math.min(k, recs.size());
        if (limit == 0) return 0.0;
        long hits = recs.subList(0, limit).stream().filter(gt::contains).count();
        return (double) hits / limit;
    }

    private double recallAtK(List<Long> recs, Set<Long> gt, int k) {
        if (gt.isEmpty()) return 0.0;
        int limit = Math.min(k, recs.size());
        long hits = recs.subList(0, limit).stream().filter(gt::contains).count();
        return (double) hits / gt.size();
    }

    private double ndcgAtK(List<Long> recs, Set<Long> gt, int k) {
        int limit = Math.min(k, recs.size());
        double dcg = 0.0;
        for (int i = 0; i < limit; i++) {
            if (gt.contains(recs.get(i))) {
                dcg += 1.0 / (Math.log(i + 2.0) / Math.log(2.0));
            }
        }
        int idealHits = Math.min(k, gt.size());
        double idcg = 0.0;
        for (int i = 0; i < idealHits; i++) {
            idcg += 1.0 / (Math.log(i + 2.0) / Math.log(2.0));
        }
        return idcg > 0 ? dcg / idcg : 0.0;
    }

    private double computeMrr(List<Long> recs, Set<Long> gt) {
        for (int i = 0; i < recs.size(); i++) {
            if (gt.contains(recs.get(i))) {
                return 1.0 / (i + 1.0);
            }
        }
        return 0.0;
    }

    private double computeIld(List<Long> recs, Map<Long, TourFeatureExtractor.TourFeature> features) {
        if (recs.size() < 2) return 0.0;
        double sumDist = 0.0;
        int pairs = 0;
        for (int i = 0; i < recs.size(); i++) {
            for (int j = i + 1; j < recs.size(); j++) {
                double sim = featureExtractor.computeTourSimilarity(features.get(recs.get(i)), features.get(recs.get(j)));
                sumDist += (1.0 - sim);
                pairs++;
            }
        }
        return pairs > 0 ? sumDist / pairs : 0.0;
    }

    private double computeGini(List<Integer> values) {
        int n = values.size();
        if (n == 0) return 0.0;
        double[] sorted = values.stream().mapToDouble(Integer::doubleValue).sorted().toArray();
        double sum = Arrays.stream(sorted).sum();
        if (sum <= 0.0) return 0.0;
        double weightedSum = 0.0;
        for (int i = 0; i < n; i++) {
            weightedSum += (2.0 * (i + 1) - n - 1) * sorted[i];
        }
        return weightedSum / (n * sum);
    }

    private double average(double[] values) {
        double s = 0.0;
        for (double v : values) s += v;
        return values.length > 0 ? s / values.length : 0.0;
    }

    private double percentile(double[] values, int p) {
        double[] copy = Arrays.copyOf(values, values.length);
        Arrays.sort(copy);
        int idx = (int) Math.ceil((p / 100.0) * copy.length) - 1;
        return copy[Math.max(0, Math.min(copy.length - 1, idx))];
    }

    /**
     * 100% 对齐 database/ 种子 SQL：10 目的地（含 ID 1-6 view_count=0）、14 线路（含全 0 view_count）、
     * 29 维标签空间（19 目的地标签 + 10 线路标签）、wyx12345 完整时序订单/咨询/收藏/行为以及 6 个协同同伴主体。
     */
    private void initRealSeedCatalogAndInteractions() {
        destinations = List.of(
                buildDest(1L, "三亚", "海南省", "三亚市", "2999", "11月-次年4月", "5天4晚", "4.8", 0),
                buildDest(2L, "张家界", "湖南省", "张家界市", "3599", "4月-10月", "5-7天", "4.7", 0),
                buildDest(3L, "九寨沟", "四川省", "阿坝州", "3899", "9月-11月", "4天3晚", "4.9", 0),
                buildDest(4L, "桂林", "广西壮族自治区", "桂林市", "2599", "4月-10月", "4-5天", "4.8", 0),
                buildDest(5L, "丽江", "云南省", "丽江市", "3299", "全年适宜", "5-6天", "4.7", 0),
                buildDest(6L, "西藏", "西藏自治区", "拉萨市", "5699", "5月-10月", "7-8天", "4.9", 0),
                buildDest(7L, "大理", "云南省", "大理市", "2899", "3月-11月", "4-5天", "4.8", 1490),
                buildDest(8L, "新疆喀纳斯", "新疆维吾尔自治区", "阿勒泰地区", "4999", "6月-10月", "6天5晚", "4.9", 1620),
                buildDest(9L, "江南乌镇", "浙江省", "嘉兴市", "1599", "3月-5月、9月-11月", "3天2晚", "4.7", 1210),
                buildDest(10L, "川西稻城亚丁", "四川省", "甘孜州", "4399", "5月-6月、9月-10月", "5-6天", "4.9", 1730)
        );
        destMap = new LinkedHashMap<>();
        for (Destination d : destinations) {
            destMap.put(d.getId(), d);
        }

        tours = List.of(
                buildTour(1L, 1L, "三亚", "三亚亚龙湾蔚蓝海岛5日纯玩游", "3299", "3899", 5, 12, "4.9", 326, 412, 1),
                buildTour(2L, 2L, "张家界", "张家界奇峰天门山全景6日深度游", "3699", "4299", 6, 16, "4.8", 248, 295, 2),
                buildTour(3L, 3L, "九寨沟", "九寨沟黄龙童话彩林4日摄影游", "3899", "4499", 4, 10, "4.9", 389, 518, 3),
                buildTour(4L, 4L, "桂林", "桂林漓江遇龙河山水5日诗画游", "2699", "3199", 5, 15, "4.8", 412, 467, 4),
                buildTour(5L, 1L, "三亚", "三亚亲子赶海浮潜6日度假营", "4599", "5299", 6, 16, "4.9", 276, 334, 5),
                buildTour(6L, 5L, "丽江", "丽江玉龙雪山蓝月谷6日人文游", "3599", "4199", 6, 12, "4.8", 305, 356, 6),
                buildTour(7L, 7L, "大理", "大理洱海环湖慢生活4日自由风小团", "2899", "3399", 4, 8, "4.9", 441, 529, 7),
                buildTour(8L, 8L, "新疆喀纳斯", "新疆喀纳斯禾木金秋秘境6日深度游", "5299", "5999", 6, 6, "4.9", 287, 388, 8),
                buildTour(9L, 9L, "江南乌镇", "江南乌镇西塘水乡3日亲子人文游", "1699", "2099", 3, 12, "4.8", 364, 492, 9),
                buildTour(10L, 10L, "川西稻城亚丁", "川西稻城亚丁三神山6日户外轻徒步", "4499", "5199", 6, 8, "4.9", 318, 421, 10),
                buildTour(11L, 6L, "西藏", "西藏拉萨布达拉宫纳木错8日朝圣游", "5899", "6699", 8, 10, "4.9", 214, 263, 11),
                buildTour(12L, 4L, "桂林", "桂林阳朔遇龙河4日亲子轻度假", "2399", "2799", 4, 16, "4.8", 198, 241, 12),
                buildTour(13L, 5L, "丽江", "丽江大理双城风花雪月5日深度游", "3399", "3999", 5, 12, "4.8", 342, 378, 13),
                buildTour(14L, 10L, "川西稻城亚丁", "川西四姑娘山双桥沟4日周末轻徒步", "2199", "2599", 4, 10, "4.9", 289, 319, 14)
        );

        // 19 个目的地标签
        destTagsMap = new LinkedHashMap<>();
        destTagsMap.put(1L, tags("海滩", "度假", "热带"));
        destTagsMap.put(2L, tags("山水", "自然", "奇观"));
        destTagsMap.put(3L, tags("自然", "湖泊", "秋天"));
        destTagsMap.put(4L, tags("山水", "漓江", "古镇"));
        destTagsMap.put(5L, tags("古城", "民族文化", "雪山"));
        destTagsMap.put(6L, tags("高原", "宗教", "文化", "雪山"));
        destTagsMap.put(7L, tags("洱海", "古城", "度假"));
        destTagsMap.put(8L, tags("湖泊", "秋天", "森林", "自然"));
        destTagsMap.put(9L, tags("水乡", "古镇", "文化"));
        destTagsMap.put(10L, tags("雪山", "高原", "自然", "湖泊"));

        // 10 个线路标签（合共 29 维标签空间）
        tourTagsMap = new LinkedHashMap<>();
        tourTagsMap.put(1L, tags("纯玩团", "海岛度假", "蜜月游"));
        tourTagsMap.put(2L, tags("纯玩团", "深度游", "跟团游"));
        tourTagsMap.put(3L, tags("纯玩团", "摄影游", "深度游"));
        tourTagsMap.put(4L, tags("纯玩团", "深度游", "人文古镇"));
        tourTagsMap.put(5L, tags("亲子游", "海岛度假", "纯玩团"));
        tourTagsMap.put(6L, tags("纯玩团", "人文古镇", "摄影游"));
        tourTagsMap.put(7L, tags("自由行", "蜜月游", "人文古镇"));
        tourTagsMap.put(8L, tags("摄影游", "深度游", "纯玩团"));
        tourTagsMap.put(9L, tags("亲子游", "人文古镇", "自由行"));
        tourTagsMap.put(10L, tags("户外轻徒步", "摄影游", "深度游"));
        tourTagsMap.put(11L, tags("深度游", "纯玩团", "摄影游"));
        tourTagsMap.put(12L, tags("亲子游", "纯玩团", "自由行"));
        tourTagsMap.put(13L, tags("人文古镇", "蜜月游", "纯玩团"));
        tourTagsMap.put(14L, tags("户外轻徒步", "纯玩团", "摄影游"));

        toursByDest = new HashMap<>();
        for (Tour t : tours) {
            toursByDest.computeIfAbsent(t.getDestinationId(), k -> new ArrayList<>()).add(t);
        }

        tourFeatures = featureExtractor.extractTourFeatures(tours, destMap, tourTagsMap, destTagsMap);
        destFeatures = featureExtractor.extractDestinationFeatures(destinations, destTagsMap, toursByDest, tourTagsMap);
        popularityScores = featureExtractor.computePopularityScores(tours, tourFeatures);
        featuredScores = featureExtractor.computeFeaturedScores(tours, tourFeatures);

        // wyx12345 真实 8 条多状态订单（对齐 20261227_01_seed_wyx12345_orders_inquiries.sql）
        wyxOrders = List.of(
                buildOrder(WYX_USER_ID, 4L, 3, LocalDateTime.of(2026, 7, 12, 10, 15)),
                buildOrder(WYX_USER_ID, 7L, 3, LocalDateTime.of(2026, 8, 8, 15, 42)),
                buildOrder(WYX_USER_ID, 8L, 3, LocalDateTime.of(2026, 9, 14, 9, 20)),
                buildOrder(WYX_USER_ID, 3L, 3, LocalDateTime.of(2026, 10, 11, 19, 8)),
                buildOrder(WYX_USER_ID, 9L, 4, LocalDateTime.of(2026, 11, 6, 14, 30)),  // 已取消
                buildOrder(WYX_USER_ID, 6L, 2, LocalDateTime.of(2026, 11, 24, 20, 16)),
                buildOrder(WYX_USER_ID, 1L, 1, LocalDateTime.of(2026, 12, 15, 11, 28)),
                buildOrder(WYX_USER_ID, 10L, 0, LocalDateTime.of(2026, 12, 24, 18, 45)) // 待付款
        );

        wyxInquiries = List.of(
                buildInquiry(WYX_USER_ID, "新疆喀纳斯", "[source=tour_detail id=8]\n咨询喀纳斯", LocalDateTime.of(2026, 9, 2, 10, 15)),
                buildInquiry(WYX_USER_ID, "九寨沟", "[source=destination_detail id=3]\n咨询九寨沟", LocalDateTime.of(2026, 10, 5, 16, 40)),
                buildInquiry(WYX_USER_ID, "丽江", "[source=tour_detail id=6]\n咨询丽江", LocalDateTime.of(2026, 11, 18, 14, 22)),
                buildInquiry(WYX_USER_ID, "三亚", "三亚避寒亲子游方案", LocalDateTime.of(2026, 12, 8, 9, 50)),
                buildInquiry(WYX_USER_ID, "川西稻城亚丁", "[source=destination_detail id=10]\n咨询稻城亚丁", LocalDateTime.of(2026, 12, 23, 20, 10)),
                buildInquiry(WYX_USER_ID, "大理 / 丽江", "大理丽江私家小团", LocalDateTime.of(2026, 12, 26, 17, 30))
        );

        wyxFavorites = List.of(
                buildFav(WYX_USER_ID, "tour", 10L, LocalDateTime.of(2026, 12, 20, 20, 15)),
                buildFav(WYX_USER_ID, "destination", 10L, LocalDateTime.of(2026, 12, 21, 18, 20)),
                buildFav(WYX_USER_ID, "tour", 14L, LocalDateTime.of(2026, 12, 22, 21, 10)),
                buildFav(WYX_USER_ID, "tour", 3L, LocalDateTime.of(2026, 12, 23, 19, 40)),
                buildFav(WYX_USER_ID, "destination", 8L, LocalDateTime.of(2026, 12, 24, 9, 30))
        );

        peerFavorites = List.of(
                buildFav(1002L, "tour", 3L, LocalDateTime.of(2026, 12, 12, 14, 10)),
                buildFav(1002L, "tour", 8L, LocalDateTime.of(2026, 12, 12, 14, 10)),
                buildFav(1002L, "tour", 10L, LocalDateTime.of(2026, 12, 12, 14, 10)),
                buildFav(1002L, "tour", 11L, LocalDateTime.of(2026, 12, 12, 14, 10)),
                buildFav(1002L, "tour", 14L, LocalDateTime.of(2026, 12, 12, 14, 10)),
                buildFav(1003L, "tour", 4L, LocalDateTime.of(2026, 12, 15, 16, 5)),
                buildFav(1003L, "tour", 6L, LocalDateTime.of(2026, 12, 15, 16, 5)),
                buildFav(1003L, "tour", 7L, LocalDateTime.of(2026, 12, 15, 16, 5)),
                buildFav(1003L, "tour", 13L, LocalDateTime.of(2026, 12, 15, 16, 5)),
                buildFav(1003L, "tour", 14L, LocalDateTime.of(2026, 12, 15, 16, 5)),
                buildFav(1004L, "tour", 1L, LocalDateTime.of(2026, 12, 18, 11, 30)),
                buildFav(1004L, "tour", 4L, LocalDateTime.of(2026, 12, 18, 11, 30)),
                buildFav(1004L, "tour", 5L, LocalDateTime.of(2026, 12, 18, 11, 30)),
                buildFav(1004L, "tour", 9L, LocalDateTime.of(2026, 12, 18, 11, 30)),
                buildFav(1004L, "tour", 12L, LocalDateTime.of(2026, 12, 18, 11, 30)),
                buildFav(1005L, "tour", 2L, LocalDateTime.of(2026, 12, 16, 10, 0)),
                buildFav(1005L, "tour", 3L, LocalDateTime.of(2026, 12, 16, 10, 0)),
                buildFav(1005L, "tour", 8L, LocalDateTime.of(2026, 12, 16, 10, 0)),
                buildFav(1005L, "tour", 10L, LocalDateTime.of(2026, 12, 16, 10, 0)),
                buildFav(1005L, "tour", 11L, LocalDateTime.of(2026, 12, 16, 10, 0))
        );

        allFavorites = new ArrayList<>(wyxFavorites);
        allFavorites.addAll(peerFavorites);

        wyxBehaviors = List.of(
                buildLog(WYX_USER_ID, null, "tour", 10L, "view", LocalDateTime.of(2026, 12, 23, 19, 12)),
                buildLog(WYX_USER_ID, null, "tour", 14L, "click_rec", LocalDateTime.of(2026, 12, 24, 10, 20)),
                buildSearchLog(WYX_USER_ID, "雪山轻徒步", LocalDateTime.of(2026, 12, 25, 15, 18)),
                buildLog(WYX_USER_ID, null, "tour", 11L, "compare", LocalDateTime.of(2026, 12, 25, 15, 40)),
                buildLog(WYX_USER_ID, null, "tour", 13L, "view", LocalDateTime.of(2026, 12, 26, 11, 5))
        );

        peerBehaviors = List.of(
                buildLog(1002L, null, "tour", 11L, "compare", LocalDateTime.of(2026, 12, 14, 9, 30)),
                buildLog(1002L, null, "tour", 2L, "view", LocalDateTime.of(2026, 12, 19, 20, 0)),
                buildLog(1003L, null, "tour", 13L, "click_rec", LocalDateTime.of(2026, 12, 20, 14, 40)),
                buildLog(1003L, null, "tour", 12L, "view", LocalDateTime.of(2026, 12, 21, 17, 15)),
                buildLog(1004L, null, "tour", 5L, "compare", LocalDateTime.of(2026, 12, 22, 10, 15)),
                buildLog(1004L, null, "tour", 9L, "view", LocalDateTime.of(2026, 12, 23, 13, 25)),
                buildLog(null, "demo-visitor-plateau-01", "tour", 10L, "view", LocalDateTime.of(2026, 12, 24, 19, 0)),
                buildLog(null, "demo-visitor-plateau-01", "tour", 14L, "click_rec", LocalDateTime.of(2026, 12, 24, 19, 10)),
                buildLog(null, "demo-visitor-plateau-01", "tour", 11L, "view", LocalDateTime.of(2026, 12, 24, 19, 22)),
                buildLog(null, "demo-visitor-island-02", "tour", 1L, "view", LocalDateTime.of(2026, 12, 25, 10, 0)),
                buildLog(null, "demo-visitor-island-02", "tour", 5L, "compare", LocalDateTime.of(2026, 12, 25, 10, 12)),
                buildLog(null, "demo-visitor-island-02", "tour", 12L, "view", LocalDateTime.of(2026, 12, 25, 10, 25))
        );

        allBehaviors = new ArrayList<>(wyxBehaviors);
        allBehaviors.addAll(peerBehaviors);

        Map<String, Map<Long, Double>> matrix = feedbackProfiler.buildGlobalTourInteractionMatrix(
                wyxOrders, wyxInquiries, allFavorites, allBehaviors, REF_NOW
        );
        cfModel = itemCfEngine.buildModel(matrix);
        assertTrue(cfModel.isEnabled(), "7 个全站交互主体应满足 Item-CF 硬门控 (>=5)");
    }

    private Destination buildDest(Long id, String name, String province, String city, String price,
                                  String bestTime, String duration, String rating, int viewCount) {
        Destination d = new Destination();
        d.setId(id); d.setName(name); d.setProvince(province); d.setCity(city);
        d.setPrice(new BigDecimal(price)); d.setBestTime(bestTime); d.setDuration(duration);
        d.setRating(new BigDecimal(rating)); d.setViewCount(viewCount); d.setStatus(1); d.setIsDeleted(0);
        return d;
    }

    private Destination copyDest(Destination src) {
        Destination d = new Destination();
        d.setId(src.getId()); d.setName(src.getName()); d.setProvince(src.getProvince()); d.setCity(src.getCity());
        d.setPrice(src.getPrice()); d.setBestTime(src.getBestTime()); d.setDuration(src.getDuration());
        d.setRating(src.getRating()); d.setViewCount(src.getViewCount()); d.setStatus(src.getStatus()); d.setIsDeleted(src.getIsDeleted());
        return d;
    }

    private Tour buildTour(Long id, Long destId, String destName, String title, String price, String origPrice,
                           int days, int maxGroup, String rating, int reviewCount, int bookingCount, int sortOrder) {
        Tour t = new Tour();
        t.setId(id); t.setDestinationId(destId); t.setDestinationName(destName); t.setTitle(title);
        t.setPrice(new BigDecimal(price)); t.setOriginalPrice(new BigDecimal(origPrice));
        t.setDurationDays(days); t.setDuration(days + "天" + Math.max(1, days - 1) + "晚");
        t.setMaxGroupSize(maxGroup); t.setRating(new BigDecimal(rating));
        t.setReviewCount(reviewCount); t.setBookingCount(bookingCount); t.setViewCount(0);
        t.setSortOrder(sortOrder); t.setStatus(1); t.setIsDeleted(0);
        return t;
    }

    private Tour copyTour(Tour src) {
        Tour t = new Tour();
        t.setId(src.getId()); t.setDestinationId(src.getDestinationId()); t.setDestinationName(src.getDestinationName());
        t.setTitle(src.getTitle()); t.setPrice(src.getPrice()); t.setOriginalPrice(src.getOriginalPrice());
        t.setDurationDays(src.getDurationDays()); t.setDuration(src.getDuration());
        t.setMaxGroupSize(src.getMaxGroupSize()); t.setRating(src.getRating());
        t.setReviewCount(src.getReviewCount()); t.setBookingCount(src.getBookingCount());
        t.setViewCount(src.getViewCount()); t.setSortOrder(src.getSortOrder());
        t.setStatus(src.getStatus()); t.setIsDeleted(src.getIsDeleted());
        return t;
    }

    private List<Tag> tags(String... names) {
        List<Tag> list = new ArrayList<>();
        long idx = 1;
        for (String name : names) {
            Tag tag = new Tag(); tag.setId(idx++); tag.setName(name); list.add(tag);
        }
        return list;
    }

    private com.yviang.gobeyond.entity.Order buildOrder(Long userId, Long tourId, int status, LocalDateTime time) {
        com.yviang.gobeyond.entity.Order o = new com.yviang.gobeyond.entity.Order();
        o.setUserId(userId); o.setTourId(tourId); o.setStatus(status); o.setCreateTime(time);
        return o;
    }

    private Inquiry buildInquiry(Long userId, String dest, String content, LocalDateTime time) {
        Inquiry i = new Inquiry(); i.setUserId(userId); i.setDestination(dest); i.setContent(content); i.setCreateTime(time);
        return i;
    }

    private UserFavorite buildFav(Long userId, String type, Long targetId, LocalDateTime time) {
        UserFavorite f = new UserFavorite(); f.setUserId(userId); f.setTargetType(type); f.setTargetId(targetId); f.setCreateTime(time);
        return f;
    }

    private UserBehaviorLog buildLog(Long userId, String visitorId, String targetType, Long targetId, String action, LocalDateTime time) {
        UserBehaviorLog l = new UserBehaviorLog();
        l.setUserId(userId); l.setVisitorId(visitorId); l.setTargetType(targetType);
        l.setTargetId(targetId); l.setActionType(action); l.setCreateTime(time);
        return l;
    }

    private UserBehaviorLog buildSearchLog(Long userId, String kw, LocalDateTime time) {
        UserBehaviorLog l = buildLog(userId, null, "search", 0L, "search", time);
        l.setMetadata("{\"keyword\":\"" + kw + "\"}");
        return l;
    }
}
