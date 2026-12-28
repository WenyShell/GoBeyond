package com.yviang.gobeyond.recommend.engine;

import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.recommend.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * 混合推荐核心融合引擎（三档自适应融合 + CF 熔断平滑重分配 + 分场景尺度对齐 MMR + 相似召回）。
 *
 * <p>核心策略与数学保证：</p>
 * <ul>
 *   <li><b>纯冷启动（{@code cold_start}）</b>：无显式偏好、有效交互为 0 且无会话筛选参数，
 *       采用 {@code seasonal 0.35 + popularity 0.45 + featured 0.20}，MMR {@code lambda = 0.62}；</li>
 *   <li><b>会话级升级（{@code session_hybrid}）</b>：游客未登录但携带会话筛选偏好参数，
 *       即时升级为 {@code cb 0.55 + seasonal 0.20 + popularity 0.15 + featured 0.10}；</li>
 *   <li><b>轻度冷启动（{@code light_hybrid}）</b>：存在显式偏好或 {@code 1 <= 有效交互 < 3}
 *       （或活跃用户因 CF 硬门控无共现），基础权重 {@code cb 0.55 + cf 0.15 + seasonal 0.15 + popularity 0.15}；</li>
 *   <li><b>活跃用户（{@code active_hybrid}）</b>：{@code 有效交互 >= 3} 且通过 Item-CF 硬门控
 *       （全站有效用户 {@code >= 5} 且存在 {@code c_ij >= 2} 共现），基础权重
 *       {@code cb 0.35 + cf 0.40 + seasonal 0.15 + popularity 0.10}；</li>
 *   <li><b>CF 权重按比例平滑重分配</b>：当全站 CF 熔断（用户数 &lt; 5）或当前主体/基准线路无任何满足
 *       {@code c_ij >= 2} 的有效共现时，将 CF 权重按比例重分配给 Content 与 Prior（确保有效权重之和恒为
 *       {@code 1.0}，无分数断崖）；当存在有效共现时同批候选共享统一权重，确保综合得分关于 {@code cfScore} 严格单调；</li>
 *   <li><b>换一组防漂移与全排除确定性降级</b>：先在全量有效上架目录完成 CF 归一化与综合打分，再于重排输出阶段
 *       过滤 {@code excludeIds}；当 {@code excludeIds} 覆盖全部候选时，确定性降级返回不重复的完整排序结果；</li>
 *   <li><b>已购同线输出阶段降权（{@code 0.30}）</b>：保留有效订单对用户画像特征的正向贡献（相似主题线路仍获正向加权），
 *       仅在最终输出排序阶段对已购同线乘以 {@code 0.30}（或 {@code excludeBooked=true} 直接排除）。</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class HybridRecommender {

    /**
     * 已支付/已完成订单同线在最终排序输出阶段的降权系数（位于推荐区间 0.25~0.35 中位值）。
     * 该系数不影响有效订单对用户标签/价位/天数画像的正向贡献。
     */
    public static final double BOOKED_TOUR_PENALTY = 0.30;

    private final TourFeatureExtractor featureExtractor;
    private final ImplicitFeedbackProfiler feedbackProfiler;
    private final ItemCfEngine itemCfEngine;
    private final DiversityReranker diversityReranker;
    private final ExplanationGenerator explanationGenerator;

    /**
     * 为指定用户/访客执行三档自适应混合推荐并完成分场景 MMR 多样性重排与可解释理由装配。
     *
     * @param activeTours   全量上架线路（内部再次防御过滤下架/售罄/已删除线路）
     * @param tourFeatures  全量有效上架目录构建的 6 维特征映射
     * @param popularityMap 全量有效上架目录构建的热度口碑先验分映射
     * @param featuredMap   全量有效上架目录构建的精选基础分映射
     * @param cfModel       Item-CF 相似度模型快照（内置全站用户数 >= 5 与 c_ij >= 2 硬门控）
     * @param profile       当前用户/访客画像
     * @param query         推荐查询参数
     * @return 完整的个性化推荐响应对象
     */
    public PersonalizedRecommendationResponse recommendPersonalized(List<Tour> activeTours,
                                                                    Map<Long, TourFeatureExtractor.TourFeature> tourFeatures,
                                                                    Map<Long, Double> popularityMap,
                                                                    Map<Long, Double> featuredMap,
                                                                    ItemCfEngine.ItemCfModel cfModel,
                                                                    ImplicitFeedbackProfiler.UserProfile profile,
                                                                    RecommendQuery query) {
        RecommendQuery effectiveQuery = query == null ? new RecommendQuery() : query;
        Map<Long, TourFeatureExtractor.TourFeature> safeFeatures =
                tourFeatures == null ? Collections.emptyMap() : tourFeatures;
        Map<Long, Double> safePopularity = popularityMap == null ? Collections.emptyMap() : popularityMap;
        Map<Long, Double> safeFeatured = featuredMap == null ? Collections.emptyMap() : featuredMap;
        Set<Long> bookedTourIds = (profile != null && profile.getBookedTourIds() != null)
                ? profile.getBookedTourIds()
                : Collections.emptySet();

        int month = effectiveQuery.getEffectiveMonth();
        int limit = effectiveQuery.getSafeLimit();
        Set<Long> excludeIds = effectiveQuery.getExcludeIds() == null ? Collections.emptySet() : effectiveQuery.getExcludeIds();
        boolean excludeBooked = effectiveQuery.isExcludeBookedEnabled();

        // 1. 先构建全量有效上架候选池（严禁提前过滤 excludeIds，彻底避免换一组引发 CF 归一化与策略档位漂移）
        List<Tour> eligibleTours = new ArrayList<>();
        Set<Long> seenIds = new HashSet<>();
        if (activeTours != null) {
            for (Tour tour : activeTours) {
                if (!isEligibleTour(tour) || !seenIds.add(tour.getId())) {
                    continue;
                }
                if (excludeBooked && bookedTourIds.contains(tour.getId())) {
                    continue;
                }
                if (safeFeatures.containsKey(tour.getId())) {
                    eligibleTours.add(tour);
                }
            }
        }

        if (eligibleTours.isEmpty()) {
            StrategyResolution resolution = resolveStrategy(profile, false);
            return PersonalizedRecommendationResponse.builder()
                    .strategy(resolution.strategy)
                    .isPersonalized(resolution.personalized)
                    .subtitle(explanationGenerator.buildSubtitle(resolution.strategy))
                    .profileSummary(feedbackProfiler.toProfileSummary(profile))
                    .items(Collections.emptyList())
                    .build();
        }

        // 2. 在全量有效候选池上计算 Item-CF 归一化得分，确保 excludeIds 变化不会导致任何分值漂移
        List<Long> eligibleTourIds = eligibleTours.stream().map(Tour::getId).toList();
        Map<Long, Double> userTourWeights = profile != null ? profile.getTourInteractionWeights() : Collections.emptyMap();
        Map<Long, ItemCfEngine.CfScoreResult> cfScores = itemCfEngine.scoreCandidates(
                cfModel, userTourWeights, eligibleTourIds
        );
        boolean hasCfCooccurrence = cfModel != null && cfModel.isEnabled() && !cfScores.isEmpty();

        // 3. 自适应三档策略与基础权重判定
        StrategyResolution resolution = resolveStrategy(profile, hasCfCooccurrence);

        // 4. 对全量有效候选池逐条打分（单条无 CF 共现时按比例平滑重分配 CF 权重至 Content 与 Prior）
        List<DiversityReranker.RankedCandidate<ScoredTourContext>> allScoredCandidates = new ArrayList<>(eligibleTours.size());
        for (Tour tour : eligibleTours) {
            TourFeatureExtractor.TourFeature feature = safeFeatures.get(tour.getId());
            double cbScore = computeUserContentScore(feature, profile);
            ItemCfEngine.CfScoreResult cfResult = cfScores.get(tour.getId());
            double cfScore = cfResult != null ? cfResult.getNormalizedScore() : 0.0;
            double seasonalScore = featureExtractor.computeSeasonalScore(feature, month);
            double popularityScore = safePopularity.getOrDefault(tour.getId(), 0.5);
            double featuredScore = safeFeatured.getOrDefault(tour.getId(), 0.5);

            // 权重平滑重分配：
            // - light_hybrid 候选无 CF 共现时，将全部 0.15 CF 权重按比例重分配至 Content 与 Prior；
            // - active_hybrid 候选因 c_ij < 2 无共现时，保留 0.10 CF 区分度并将余下 0.30 按比例平滑重分配，
            //   既消除 40% 分数断崖（避免低共现强内容匹配被误杀），又保证强 CF 共现项(cfScore=1.0)仍保持优势。
            StrategyWeightsVO itemWeights = resolution.weights;
            if (cfScore <= 0.0 && itemWeights.getCf() > 0.0) {
                double retainCf = "active_hybrid".equals(resolution.strategy) ? 0.10 : 0.0;
                itemWeights = redistributeCfWeight(itemWeights, retainCf);
            }

            double rawScore = itemWeights.getCb() * cbScore
                    + itemWeights.getCf() * cfScore
                    + itemWeights.getSeasonal() * seasonalScore
                    + itemWeights.getPopularity() * popularityScore
                    + itemWeights.getFeatured() * featuredScore;

            // 已购同线仅在最终排序输出阶段降权 0.30，不削弱其对用户画像的正向贡献
            double bookedPenalty = bookedTourIds.contains(tour.getId()) ? BOOKED_TOUR_PENALTY : 1.0;
            double finalScore = TourFeatureExtractor.clamp01(rawScore * bookedPenalty);

            ScoreBreakdownVO breakdown = ScoreBreakdownVO.builder()
                    .contentScore(round4(cbScore))
                    .cfScore(round4(cfScore))
                    .seasonalScore(round4(seasonalScore))
                    .popularityScore(round4(popularityScore))
                    .featuredScore(round4(featuredScore))
                    .bookedPenalty(bookedPenalty)
                    .finalScore(round4(finalScore))
                    .build();

            Long anchorId = cfResult != null ? cfResult.getAnchorTourId() : null;
            ScoredTourContext ctx = new ScoredTourContext(tour, feature, breakdown, itemWeights, anchorId);
            allScoredCandidates.add(new DiversityReranker.RankedCandidate<>(tour.getId(), tour.getDestinationId(), finalScore, ctx));
        }

        // 5. 在重排输出阶段过滤 excludeIds；若 excludeIds 覆盖全部候选，确定性降级回全量有效池（不抛异常、无重复）
        List<DiversityReranker.RankedCandidate<ScoredTourContext>> rerankPool;
        if (excludeIds.isEmpty()) {
            rerankPool = allScoredCandidates;
        } else {
            List<DiversityReranker.RankedCandidate<ScoredTourContext>> remainingAfterExclude = new ArrayList<>(allScoredCandidates.size());
            for (DiversityReranker.RankedCandidate<ScoredTourContext> rc : allScoredCandidates) {
                if (!excludeIds.contains(rc.getTourId())) {
                    remainingAfterExclude.add(rc);
                }
            }
            rerankPool = remainingAfterExclude.isEmpty() ? allScoredCandidates : remainingAfterExclude;
        }

        // 6. 按场景选择 MMR 平衡系数 lambda 并执行尺度对齐重排 + Top-6 同目的地限流
        double mmrLambda = resolveMmrLambda(resolution.strategy, effectiveQuery);
        List<DiversityReranker.RankedCandidate<ScoredTourContext>> reranked = diversityReranker.rerank(
                rerankPool, safeFeatures, limit, mmrLambda, DiversityReranker.MAX_PER_DESTINATION_IN_TOP
        );

        // 7. 生成自然编辑部可解释理由并组装 VO
        List<RecommendedTourVO> items = new ArrayList<>(reranked.size());
        Map<Long, String> primaryActions = profile != null ? profile.getTourPrimaryAction() : Collections.emptyMap();
        for (DiversityReranker.RankedCandidate<ScoredTourContext> rc : reranked) {
            ScoredTourContext ctx = rc.getPayload();
            TourFeatureExtractor.TourFeature anchorFeature = ctx.anchorTourId != null
                    ? safeFeatures.get(ctx.anchorTourId)
                    : null;
            String anchorAction = ctx.anchorTourId != null ? primaryActions.get(ctx.anchorTourId) : null;

            ExplanationGenerator.ExplanationResult explanation = explanationGenerator.explainHybridTour(
                    ctx.feature, profile, anchorFeature, anchorAction, ctx.breakdown, ctx.weights, month
            );

            items.add(RecommendedTourVO.builder()
                    .tour(ctx.tour)
                    .matchScore(ctx.breakdown.getFinalScore())
                    .strategy(resolution.strategy)
                    .reasonCode(explanation.getReasonCode())
                    .reasonText(explanation.getReasonText())
                    .reasonTone(explanation.getReasonTone())
                    .reasons(explanation.getReasons())
                    .matchTags(explanation.getMatchTags())
                    .scoreBreakdown(ctx.breakdown)
                    .weights(ctx.weights)
                    .build());
        }

        return PersonalizedRecommendationResponse.builder()
                .strategy(resolution.strategy)
                .isPersonalized(resolution.personalized)
                .subtitle(explanationGenerator.buildSubtitle(resolution.strategy))
                .profileSummary(feedbackProfiler.toProfileSummary(profile))
                .items(items)
                .build();
    }

    /**
     * 为指定基准线路推荐相似线路（融合 6 维内容相似度 + Item-CF 共现相似度 + 轻微当季加成，自动排除自身）。
     *
     * <p>相似线路场景使用更高的相关性锚定系数 {@code lambda = 0.85}；当 CF 熔断或无共现时，
     * 将 CF 权重按比例平滑重分配给内容相似度与当季分（权重和恒为 1.0）。</p>
     *
     * @param sourceTourId 基准线路ID
     * @param activeTours  上架线路集合
     * @param tourFeatures 线路特征映射
     * @param cfModel      Item-CF 模型
     * @param month        当前月份
     * @param limit        返回条数
     * @return 相似线路列表
     */
    public List<RecommendedTourVO> recommendSimilarTours(Long sourceTourId,
                                                         List<Tour> activeTours,
                                                         Map<Long, TourFeatureExtractor.TourFeature> tourFeatures,
                                                         ItemCfEngine.ItemCfModel cfModel,
                                                         int month,
                                                         int limit) {
        if (sourceTourId == null || limit <= 0 || activeTours == null || tourFeatures == null
                || !tourFeatures.containsKey(sourceTourId)) {
            return Collections.emptyList();
        }
        TourFeatureExtractor.TourFeature sourceFeature = tourFeatures.get(sourceTourId);
        List<DiversityReranker.RankedCandidate<SimilarTourContext>> candidates = new ArrayList<>();
        StrategyWeightsVO baseWithCf = StrategyWeightsVO.builder()
                .cb(0.65).cf(0.25).seasonal(0.10).popularity(0.0).featured(0.0).build();
        StrategyWeightsVO baseNoCf = redistributeCfWeight(baseWithCf);

        boolean hasAnyCf = false;
        if (cfModel != null && cfModel.isEnabled()) {
            for (Tour tour : activeTours) {
                if (isEligibleTour(tour) && !sourceTourId.equals(tour.getId())
                        && tourFeatures.containsKey(tour.getId())
                        && cfModel.similarity(sourceTourId, tour.getId()) > 0.0) {
                    hasAnyCf = true;
                    break;
                }
            }
        }
        StrategyWeightsVO unifiedWeights = hasAnyCf ? baseWithCf : baseNoCf;

        Set<Long> seenIds = new HashSet<>();
        for (Tour tour : activeTours) {
            if (!isEligibleTour(tour) || sourceTourId.equals(tour.getId()) || !seenIds.add(tour.getId())) {
                continue;
            }
            TourFeatureExtractor.TourFeature candFeature = tourFeatures.get(tour.getId());
            if (candFeature == null) {
                continue;
            }
            double contentSim = featureExtractor.computeTourSimilarity(sourceFeature, candFeature);
            double cfSim = hasAnyCf ? cfModel.similarity(sourceTourId, tour.getId()) : 0.0;
            double seasonalScore = featureExtractor.computeSeasonalScore(candFeature, month);

            double score = TourFeatureExtractor.clamp01(
                    unifiedWeights.getCb() * contentSim
                            + unifiedWeights.getCf() * cfSim
                            + unifiedWeights.getSeasonal() * seasonalScore
            );

            ScoreBreakdownVO breakdown = ScoreBreakdownVO.builder()
                    .contentScore(round4(contentSim))
                    .cfScore(round4(cfSim))
                    .seasonalScore(round4(seasonalScore))
                    .popularityScore(0.0)
                    .featuredScore(0.0)
                    .bookedPenalty(1.0)
                    .finalScore(round4(score))
                    .build();

            candidates.add(new DiversityReranker.RankedCandidate<>(
                    tour.getId(), tour.getDestinationId(), score,
                    new SimilarTourContext(tour, candFeature, breakdown, unifiedWeights, cfSim)
            ));
        }

        // 相似线路场景采用 lambda = 0.85，优先保证高相似相关性并适度去重
        List<DiversityReranker.RankedCandidate<SimilarTourContext>> reranked = diversityReranker.rerank(
                candidates, tourFeatures, limit,
                DiversityReranker.LAMBDA_SIMILAR_TOUR,
                DiversityReranker.MAX_PER_DESTINATION_IN_TOP
        );

        List<RecommendedTourVO> result = new ArrayList<>(reranked.size());
        for (DiversityReranker.RankedCandidate<SimilarTourContext> rc : reranked) {
            SimilarTourContext ctx = rc.getPayload();
            ExplanationGenerator.ExplanationResult exp = explanationGenerator.explainSimilarTour(
                    sourceFeature, ctx.feature, ctx.cfSim, month
            );
            result.add(RecommendedTourVO.builder()
                    .tour(ctx.tour)
                    .matchScore(ctx.breakdown.getFinalScore())
                    .strategy("similar_tour")
                    .reasonCode(exp.getReasonCode())
                    .reasonText(exp.getReasonText())
                    .reasonTone(exp.getReasonTone())
                    .reasons(exp.getReasons())
                    .matchTags(exp.getMatchTags())
                    .scoreBreakdown(ctx.breakdown)
                    .weights(ctx.weights)
                    .build());
        }
        return result;
    }

    /**
     * 为指定目的地推荐相似目的地（多模态融合 + 温和逆流行度去偏，自动排除自身）。
     *
     * <p>多模态相似度融合：标签 TF-IDF 余弦 + 价格高斯核 + 天数高斯核 + 季节月度 Jaccard；
     * 逆流行度调节仅基于旗下有效在售线路的 {@code avg(booking_count)} 对数归一化值，
     * 严禁使用 {@code sum(booking_count)} 与 {@code view_count}，防止热门目的地跨查询霸榜。</p>
     *
     * @param sourceDestId       基准目的地ID
     * @param activeDestinations 上架目的地集合
     * @param destFeatures       目的地特征映射
     * @param limit              返回条数
     * @return 相似目的地推荐列表
     */
    public List<RecommendedDestinationVO> recommendSimilarDestinations(Long sourceDestId,
                                                                       List<Destination> activeDestinations,
                                                                       Map<Long, TourFeatureExtractor.DestinationFeature> destFeatures,
                                                                       int limit) {
        if (sourceDestId == null || limit <= 0 || activeDestinations == null || destFeatures == null
                || !destFeatures.containsKey(sourceDestId)) {
            return Collections.emptyList();
        }
        TourFeatureExtractor.DestinationFeature sourceFeature = destFeatures.get(sourceDestId);
        List<ScoredDestCandidate> scored = new ArrayList<>();
        Set<Long> seenIds = new HashSet<>();

        for (Destination dest : activeDestinations) {
            if (dest == null || dest.getId() == null || sourceDestId.equals(dest.getId()) || !seenIds.add(dest.getId())) {
                continue;
            }
            if (!Integer.valueOf(1).equals(dest.getStatus())
                    || (dest.getIsDeleted() != null && dest.getIsDeleted() != 0)) {
                continue;
            }
            TourFeatureExtractor.DestinationFeature candFeature = destFeatures.get(dest.getId());
            if (candFeature == null) {
                continue;
            }
            double sim = featureExtractor.computeDestinationSimilarity(sourceFeature, candFeature);
            double invPopFactor = featureExtractor.computeDestinationInversePopularityFactor(candFeature);
            double debiasedScore = TourFeatureExtractor.clamp01(sim * invPopFactor);
            scored.add(new ScoredDestCandidate(dest, candFeature, debiasedScore));
        }

        scored.sort(Comparator.comparingDouble((ScoredDestCandidate s) -> s.score).reversed()
                .thenComparing(s -> s.destination.getId()));

        int count = Math.min(limit, scored.size());
        List<RecommendedDestinationVO> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ScoredDestCandidate s = scored.get(i);
            ExplanationGenerator.ExplanationResult exp = explanationGenerator.explainSimilarDestination(
                    sourceFeature, s.feature
            );
            result.add(RecommendedDestinationVO.builder()
                    .destination(s.destination)
                    .matchScore(round4(s.score))
                    .reasonCode(exp.getReasonCode())
                    .reasonText(exp.getReasonText())
                    .reasonTone(exp.getReasonTone())
                    .matchTags(exp.getMatchTags())
                    .build());
        }
        return result;
    }

    /**
     * 计算单条线路与用户内容画像的综合匹配分 [0, 1]。
     *
     * @param feature 线路 6 维特征
     * @param profile 用户画像
     * @return 内容匹配得分 [0, 1]
     */
    public double computeUserContentScore(TourFeatureExtractor.TourFeature feature,
                                          ImplicitFeedbackProfiler.UserProfile profile) {
        if (feature == null || profile == null) {
            return 0.0;
        }
        double weightedSum = 0.0;
        double weightTotal = 0.0;

        // 1. 标签余弦相似度（含显式标签额外命中增益）
        if (profile.getTagVector() != null && !profile.getTagVector().isEmpty()) {
            double tagCos = TourFeatureExtractor.cosineSimilaritySparse(profile.getTagVector(), feature.getTagTfIdf());
            // 显式指定标签直接命中时给予更直观的召回区分度
            if (profile.getExplicitTagSet() != null && !profile.getExplicitTagSet().isEmpty()) {
                long hits = feature.getTags().stream().filter(profile.getExplicitTagSet()::contains).count();
                double explicitHitRatio = (double) hits / profile.getExplicitTagSet().size();
                tagCos = Math.min(1.0, 0.55 * tagCos + 0.45 * explicitHitRatio);
            }
            weightedSum += 0.45 * tagCos;
            weightTotal += 0.45;
        }

        // 2. 价格对数高斯核（sigma_ln(p) = 0.30）+ 预算分档匹配
        if (profile.getPreferredLogPrice() != null) {
            double priceSim = TourFeatureExtractor.computePriceSimilarity(
                    profile.getPreferredLogPrice(), profile.getPreferredBudgetLevel(),
                    feature.getLogPrice(), feature.getPriceTier()
            );
            weightedSum += 0.20 * priceSim;
            weightTotal += 0.20;
        }

        // 3. 行程天数高斯核匹配（校准带宽 sigma_days = 1.5）
        if (profile.getPreferredDays() != null) {
            double daysSim = TourFeatureExtractor.gaussianKernel(
                    feature.getDurationDays() - profile.getPreferredDays(),
                    TourFeatureExtractor.DURATION_SIGMA
            );
            weightedSum += 0.15 * daysSim;
            weightTotal += 0.15;
        }

        // 4. 目的地/地理分层亲和度
        if (profile.getDestinationWeights() != null && !profile.getDestinationWeights().isEmpty()
                && feature.getDestinationId() != null) {
            double maxDestW = profile.getDestinationWeights().values().stream()
                    .mapToDouble(Double::doubleValue).max().orElse(1.0);
            double destW = profile.getDestinationWeights().getOrDefault(feature.getDestinationId(), 0.0);
            double geoAffinity = maxDestW > 0.0 ? Math.min(1.0, destW / maxDestW) : 0.0;
            weightedSum += 0.10 * geoAffinity;
            weightTotal += 0.10;
        }

        // 5. 季节偏好余弦相似度
        if (profile.getPreferredSeasonalVector() != null) {
            double seasonPrefSim = TourFeatureExtractor.cosineSimilarityDense(
                    profile.getPreferredSeasonalVector(), feature.getSeasonalVector()
            );
            weightedSum += 0.10 * seasonPrefSim;
            weightTotal += 0.10;
        }

        if (weightTotal <= 0.0) {
            return 0.0;
        }
        return TourFeatureExtractor.clamp01(weightedSum / weightTotal);
    }

    /**
     * 按推荐策略与查询场景解析 MMR 平衡系数 lambda：
     * <ul>
     *   <li>换一组（{@code excludeIds} 非空或 {@code scene = "refresh"}）或纯冷启动（{@code cold_start}）：{@code 0.62}；</li>
     *   <li>个性化首页及其他常规个性化场景：{@code 0.75}。</li>
     * </ul>
     *
     * @param strategy 当前生效策略标识
     * @param query    推荐查询参数
     * @return 场景对应的 MMR lambda
     */
    public double resolveMmrLambda(String strategy, RecommendQuery query) {
        boolean isRefresh = query != null
                && ((query.getExcludeIds() != null && !query.getExcludeIds().isEmpty())
                || "refresh".equalsIgnoreCase(query.getScene()));
        boolean isColdStart = "cold_start".equals(strategy);
        if (isRefresh || isColdStart) {
            return DiversityReranker.LAMBDA_EXPLORE_REFRESH;
        }
        return DiversityReranker.LAMBDA_PERSONALIZED_HOME;
    }

    /**
     * 将全部被熔断或缺失的 CF 权重按比例平滑重分配给 Content（CB）与 Prior（Seasonal / Popularity / Featured），
     * 确保有效权重之和恒等于 {@code 1.0000}。
     *
     * @param base 原策略权重
     * @return 重分配后的权重（{@code cf = 0.0}，总和 {@code = 1.0000}）
     */
    public static StrategyWeightsVO redistributeCfWeight(StrategyWeightsVO base) {
        return redistributeCfWeight(base, 0.0);
    }

    /**
     * 将超出 {@code retainCfWeight} 部分的 CF 权重按比例平滑重分配给 Content（CB）与 Prior，
     * 确保有效权重之和恒等于 {@code 1.0000}。
     *
     * @param base           原策略权重
     * @param retainCfWeight 保留的 CF 权重（0.0 表示全额重分配；active_hybrid 单条无共现时保留 0.10 防倒挂）
     * @return 重分配后的权重（总和 {@code = 1.0000}）
     */
    public static StrategyWeightsVO redistributeCfWeight(StrategyWeightsVO base, double retainCfWeight) {
        if (base == null || base.getCf() <= 0.0) {
            return base;
        }
        double keptCf = round4(Math.max(0.0, Math.min(base.getCf(), retainCfWeight)));
        double targetNonCfSum = 1.0 - keptCf;
        double nonCfSum = base.getCb() + base.getSeasonal() + base.getPopularity() + base.getFeatured();
        if (nonCfSum <= 1e-9) {
            return StrategyWeightsVO.builder()
                    .cb(round4(targetNonCfSum)).cf(keptCf).seasonal(0.0).popularity(0.0).featured(0.0).build();
        }
        double scale = targetNonCfSum / nonCfSum;
        double cb = round4(base.getCb() * scale);
        double seasonal = round4(base.getSeasonal() * scale);
        double popularity = round4(base.getPopularity() * scale);
        double featured = round4(base.getFeatured() * scale);

        // 将 4 位小数舍入误差（至多 ±0.0002）吸收到最大非零维度，确保权重和严格等于 1.0000
        double diff = round4(1.0 - (keptCf + cb + seasonal + popularity + featured));
        if (Math.abs(diff) > 0.0) {
            if (cb >= seasonal && cb >= popularity && cb >= featured) {
                cb = round4(cb + diff);
            } else if (seasonal >= popularity && seasonal >= featured) {
                seasonal = round4(seasonal + diff);
            } else if (popularity >= featured) {
                popularity = round4(popularity + diff);
            } else {
                featured = round4(featured + diff);
            }
        }
        return StrategyWeightsVO.builder()
                .cb(cb)
                .cf(keptCf)
                .seasonal(seasonal)
                .popularity(popularity)
                .featured(featured)
                .build();
    }

    /**
     * 根据用户画像交互量、显式偏好、会话筛选及 CF 硬门控共现状态判定生效推荐档位与权重。
     */
    StrategyResolution resolveStrategy(ImplicitFeedbackProfiler.UserProfile profile, boolean hasCfCooccurrence) {
        int interactions = profile != null ? profile.getEffectiveInteractionCount() : 0;
        boolean hasExplicit = profile != null && profile.isHasExplicitPreferences();
        boolean hasSessionFilters = profile != null && profile.isHasSessionFilters();

        // 档位 3：活跃用户（有效交互 >= 3 且通过 CF 硬门控并存在有效共现）
        if (interactions >= 3 && hasCfCooccurrence) {
            return new StrategyResolution(
                    "active_hybrid",
                    true,
                    StrategyWeightsVO.builder()
                            .cb(0.35)
                            .cf(0.40)
                            .seasonal(0.15)
                            .popularity(0.10)
                            .featured(0.0)
                            .build()
            );
        }

        // 档位 2：轻度冷启动（有显式偏好，或 1 <= 有效交互 < 3，或活跃用户因 CF 硬门控无有效共现）
        if (hasExplicit || interactions >= 1) {
            StrategyWeightsVO lightBase = StrategyWeightsVO.builder()
                    .cb(0.55)
                    .cf(0.15)
                    .seasonal(0.15)
                    .popularity(0.15)
                    .featured(0.0)
                    .build();
            StrategyWeightsVO effectiveWeights = hasCfCooccurrence ? lightBase : redistributeCfWeight(lightBase);
            return new StrategyResolution("light_hybrid", true, effectiveWeights);
        }

        // 档位 1B：游客纯冷启动但携带会话筛选偏好 -> 自动升级为会话级 CB 融合
        if (hasSessionFilters) {
            return new StrategyResolution(
                    "session_hybrid",
                    true,
                    StrategyWeightsVO.builder()
                            .cb(0.55)
                            .cf(0.0)
                            .seasonal(0.20)
                            .popularity(0.15)
                            .featured(0.10)
                            .build()
            );
        }

        // 档位 1A：纯冷启动兜底（seasonal 0.35 + popularity 0.45 + featured 0.20）
        return new StrategyResolution(
                "cold_start",
                false,
                StrategyWeightsVO.builder()
                        .cb(0.0)
                        .cf(0.0)
                        .seasonal(0.35)
                        .popularity(0.45)
                        .featured(0.20)
                        .build()
        );
    }

    private boolean isEligibleTour(Tour tour) {
        if (tour == null || tour.getId() == null) {
            return false;
        }
        // 严格过滤下架(0)与售罄(2)线路，仅推荐上架(1)且未删除线路
        return Integer.valueOf(1).equals(tour.getStatus())
                && (tour.getIsDeleted() == null || tour.getIsDeleted() == 0);
    }

    private static double round4(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).doubleValue();
    }

    record StrategyResolution(String strategy, boolean personalized, StrategyWeightsVO weights) {
    }

    private record ScoredTourContext(Tour tour,
                                     TourFeatureExtractor.TourFeature feature,
                                     ScoreBreakdownVO breakdown,
                                     StrategyWeightsVO weights,
                                     Long anchorTourId) {
    }

    private record SimilarTourContext(Tour tour,
                                      TourFeatureExtractor.TourFeature feature,
                                      ScoreBreakdownVO breakdown,
                                      StrategyWeightsVO weights,
                                      double cfSim) {
    }

    private record ScoredDestCandidate(Destination destination,
                                       TourFeatureExtractor.DestinationFeature feature,
                                       double score) {
    }
}
