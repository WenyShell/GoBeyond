package com.yviang.gobeyond.recommend.engine;

import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Tag;
import com.yviang.gobeyond.entity.Tour;
import lombok.Builder;
import lombok.Getter;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 旅游线路与目的地内容特征提取器（基于内容推荐 CB 与相似召回的核心算子）。
 *
 * <p>本组件无状态、线程安全，负责在全量有效上架目录上构建 6 维归一化特征与先验得分，
 * 并严格规避脏数据（全 0 的 {@code tour.view_count}、ID 1-6 缺失的 {@code destination.view_count}、
 * 空价格/0 评分/空标签与除零风险）：</p>
 * <ol>
 *   <li>目的地/省市及大区分层地理特征；</li>
 *   <li>融合 {@code tour_tag} 与 {@code destination_tag} 的 29 维平滑 TF-IDF 稀疏标签向量
 *       （去除 +1 底座：{@code idf = max(0, ln((N + 1) / (df + 0.5)))}，并对 {@code df / N > 0.65}
 *       的高频泛标签如“纯玩团”施加 {@code 0.25} 阻尼）；</li>
 *   <li>12 月份季节气候适配向量与季节月度 Jaccard 相似度；</li>
 *   <li>价格分档 + 校准带宽的对数连续高斯核（{@code sigma_ln(p) = 0.30}）；</li>
 *   <li>行程天数分档 + 校准带宽的连续高斯核（{@code sigma_days = 1.5}）；</li>
 *   <li>团型亲密度 + 贝叶斯平滑评分（先验样本量 {@code m = 50} 向有效全局均值 {@code C} 收缩）。</li>
 * </ol>
 */
@Component
public class TourFeatureExtractor {

    /** 价格分档阈值：经济型上限（不含） */
    public static final double BUDGET_MAX_PRICE = 2600.0;
    /** 价格分档阈值：舒适型上限（含） */
    public static final double COMFORT_MAX_PRICE = 4500.0;

    /**
     * 对数价格高斯核带宽 sigma_ln(p) = 0.30。
     * 选值依据：14 条在售线路价格横跨 1699~5899 元，带宽 0.30 下同档价差(±15%)核值 > 0.89，
     * 跨两档价差(2x)核值压低至 ~0.07，有效防止小样本区分度坍塌。
     */
    public static final double PRICE_LOG_SIGMA = 0.30;

    /**
     * 行程天数高斯核带宽 sigma_days = 1.5。
     * 选值依据：线路天数集中在 3~8 天，带宽 1.5 下相差 1 天核值约 0.80，相差 2 天降至 0.41，
     * 能清晰区分短途周末线(3-4天)、中线(5-6天)与长线(7-8天)。
     */
    public static final double DURATION_SIGMA = 1.5;

    /**
     * 贝叶斯评分平滑先验样本量 m = 50。
     * 选值依据：在 198~441 条评价规模下，m = 50 可稳定抑制新线或极少评价线路的评分虚高，
     * 同时保留成熟高口碑线路的区分度。
     */
    public static final double BAYESIAN_PRIOR_WEIGHT = 50.0;

    /** 高频泛标签判定阈值（文档频率占比 df / N > 0.65） */
    public static final double HIGH_FREQ_TAG_RATIO_THRESHOLD = 0.65;

    /** 高频泛标签（如“纯玩团”）IDF 阻尼系数 */
    public static final double HIGH_FREQ_TAG_DAMPING = 0.25;

    /** 相似目的地温和逆流行度调节系数（基于旗下有效线路 avg(booking_count) 归一化） */
    public static final double DEST_INV_POP_ALPHA = 0.18;

    /** 贝叶斯平滑默认全局均值 C（仅在全语料无有效评分时兜底） */
    private static final double DEFAULT_GLOBAL_RATING = 4.8;

    /** 默认兜底价格（仅在全语料无有效正价格时使用） */
    private static final double DEFAULT_FALLBACK_PRICE = 3000.0;

    /** 6 维线路内容相似度融合权重（总和 = 1.00） */
    private static final double W_TAG_TFIDF = 0.36;
    private static final double W_GEO = 0.14;
    private static final double W_SEASON = 0.14;
    private static final double W_PRICE = 0.14;
    private static final double W_DAYS = 0.12;
    private static final double W_GROUP_QUALITY = 0.10;

    /** 相似目的地多模态相似度融合权重（标签 + 价格高斯核 + 天数高斯核 + 季节月度 Jaccard，总和 = 1.00） */
    private static final double W_DEST_TAG = 0.45;
    private static final double W_DEST_PRICE = 0.20;
    private static final double W_DEST_DAYS = 0.15;
    private static final double W_DEST_SEASON_JACCARD = 0.20;

    /** 季节月度 Jaccard 判定“适宜出行月”的阈值 */
    private static final double SEASON_PEAK_THRESHOLD = 0.80;

    private static final double EPSILON = 1e-9;

    private static final Pattern MONTH_RANGE_PATTERN = Pattern.compile("(\\d{1,2})月\\s*[-~至到]\\s*(?:次年)?(\\d{1,2})月");
    private static final Pattern SINGLE_MONTH_PATTERN = Pattern.compile("(\\d{1,2})月");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+)");

    private static final Map<String, String> PROVINCE_TO_REGION = Map.ofEntries(
            Map.entry("四川省", "southwest"),
            Map.entry("云南省", "southwest"),
            Map.entry("西藏自治区", "southwest"),
            Map.entry("贵州省", "southwest"),
            Map.entry("重庆市", "southwest"),
            Map.entry("海南省", "south_coast"),
            Map.entry("广西壮族自治区", "south_coast"),
            Map.entry("广东省", "south_coast"),
            Map.entry("福建省", "south_coast"),
            Map.entry("浙江省", "east_central"),
            Map.entry("江苏省", "east_central"),
            Map.entry("上海市", "east_central"),
            Map.entry("安徽省", "east_central"),
            Map.entry("湖南省", "east_central"),
            Map.entry("湖北省", "east_central"),
            Map.entry("江西省", "east_central"),
            Map.entry("新疆维吾尔自治区", "northwest"),
            Map.entry("青海省", "northwest"),
            Map.entry("甘肃省", "northwest"),
            Map.entry("陕西省", "northwest"),
            Map.entry("内蒙古自治区", "northwest")
    );

    /**
     * 批量提取全量有效在售线路的 6 维内容特征向量，返回按 {@code tourId} 索引的不可变映射。
     *
     * <p>每条线路自动融合自身产品标签（{@code tour_tag}）与所属目的地标签（{@code destination_tag}），
     * 统一映射到完整的 29 维标签空间并执行去底座+高频阻尼 TF-IDF 归一化。</p>
     *
     * @param activeTours 上架线路列表
     * @param destMap     目的地ID到目的地实体的映射
     * @param tourTagsMap 线路ID到产品标签列表的映射
     * @param destTagsMap 目的地ID到目的地标签列表的映射
     * @return {@code tourId -> TourFeature} 不可变映射
     */
    public Map<Long, TourFeature> extractTourFeatures(List<Tour> activeTours,
                                                      Map<Long, Destination> destMap,
                                                      Map<Long, List<Tag>> tourTagsMap,
                                                      Map<Long, List<Tag>> destTagsMap) {
        if (activeTours == null || activeTours.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, Destination> safeDestMap = destMap == null ? Collections.emptyMap() : destMap;
        Map<Long, List<Tag>> safeTourTagsMap = tourTagsMap == null ? Collections.emptyMap() : tourTagsMap;
        Map<Long, List<Tag>> safeDestTagsMap = destTagsMap == null ? Collections.emptyMap() : destTagsMap;

        // 第一步：收集每条有效线路融合后的标签集合（tour_tag + destination_tag），统计 DF、全局均值评分 C 与有效均价
        Map<Long, List<String>> rawTagListByTour = new HashMap<>();
        Map<String, Integer> docFreq = new HashMap<>();
        double ratingSum = 0.0;
        int ratingCount = 0;
        double priceSum = 0.0;
        int priceCount = 0;

        for (Tour tour : activeTours) {
            if (tour == null || tour.getId() == null) {
                continue;
            }
            Destination dest = tour.getDestinationId() != null ? safeDestMap.get(tour.getDestinationId()) : null;
            LinkedHashSet<String> mergedTags = new LinkedHashSet<>();

            List<Tag> tTags = safeTourTagsMap.containsKey(tour.getId())
                    ? safeTourTagsMap.get(tour.getId())
                    : tour.getTags();
            collectValidTagNames(mergedTags, tTags);

            List<Tag> dTags = null;
            if (tour.getDestinationId() != null) {
                dTags = safeDestTagsMap.containsKey(tour.getDestinationId())
                        ? safeDestTagsMap.get(tour.getDestinationId())
                        : (dest != null ? dest.getTags() : null);
            }
            collectValidTagNames(mergedTags, dTags);

            List<String> tagList = new ArrayList<>(mergedTags);
            rawTagListByTour.put(tour.getId(), tagList);
            for (String tag : tagList) {
                docFreq.merge(tag, 1, Integer::sum);
            }
            if (isValidRating(tour.getRating())) {
                ratingSum += tour.getRating().doubleValue();
                ratingCount++;
            }
            if (tour.getPrice() != null && tour.getPrice().doubleValue() > 0.0) {
                priceSum += tour.getPrice().doubleValue();
                priceCount++;
            }
        }

        double globalMeanRating = ratingCount > 0 ? ratingSum / ratingCount : DEFAULT_GLOBAL_RATING;
        double fallbackPrice = priceCount > 0 ? priceSum / priceCount : DEFAULT_FALLBACK_PRICE;
        int corpusSize = Math.max(1, rawTagListByTour.size());

        // 第二步：计算每条线路的 6 维归一化特征
        Map<Long, TourFeature> result = new LinkedHashMap<>();
        for (Tour tour : activeTours) {
            if (tour == null || tour.getId() == null) {
                continue;
            }
            Destination dest = tour.getDestinationId() != null ? safeDestMap.get(tour.getDestinationId()) : null;
            List<String> tagList = rawTagListByTour.getOrDefault(tour.getId(), Collections.emptyList());

            Map<String, Double> tfidfVec = buildNormalizedTfIdf(tagList, docFreq, corpusSize);
            double[] seasonalVec = buildSeasonalVector(
                    dest != null ? dest.getBestTime() : null,
                    tagList,
                    tour.getTitle(),
                    tour.getSubtitle()
            );

            double resolvedPrice = (tour.getPrice() != null && tour.getPrice().doubleValue() > 0.0)
                    ? tour.getPrice().doubleValue()
                    : fallbackPrice;
            double price = Math.max(1.0, resolvedPrice);
            double logPrice = Math.log(price);
            String priceTier = classifyBudgetLevel(price);

            int days = resolveDurationDays(tour.getDurationDays(), tour.getDuration());
            String daysTier = classifyDaysRange(days);

            int maxGroup = resolveMaxGroupSize(tour.getMaxGroupSize(), tour.getGroupSize());
            double groupScore = normalizeGroupSizeIntimacy(maxGroup);

            // 贝叶斯评分平滑：R_bayes = (m * C + v * R) / (m + v)，m = 50；缺失或非法评分时 v = 0 平滑至全局均值 C
            boolean hasValidRating = isValidRating(tour.getRating());
            double rawRating = hasValidRating ? tour.getRating().doubleValue() : globalMeanRating;
            int votes = hasValidRating ? resolveRatingVotes(tour.getReviewCount(), tour.getBookingCount()) : 0;
            double bayesianRating = computeBayesianRating(rawRating, votes, globalMeanRating);
            double normalizedQuality = clamp01((bayesianRating - 3.5) / 1.5);

            String province = dest != null ? safeTrim(dest.getProvince()) : "";
            String city = dest != null ? safeTrim(dest.getCity()) : "";
            String destName = dest != null ? safeTrim(dest.getName()) : safeTrim(tour.getDestinationName());
            String region = PROVINCE_TO_REGION.getOrDefault(province, "");

            TourFeature feature = TourFeature.builder()
                    .tourId(tour.getId())
                    .destinationId(tour.getDestinationId())
                    .destinationName(destName)
                    .province(province)
                    .city(city)
                    .region(region)
                    .tags(Collections.unmodifiableList(tagList))
                    .tagTfIdf(Collections.unmodifiableMap(tfidfVec))
                    .seasonalVector(seasonalVec)
                    .price(price)
                    .logPrice(logPrice)
                    .priceTier(priceTier)
                    .durationDays(days)
                    .daysTier(daysTier)
                    .maxGroupSize(maxGroup)
                    .groupIntimacyScore(groupScore)
                    .bayesianRating(bayesianRating)
                    .qualityScore(normalizedQuality)
                    .build();

            result.put(tour.getId(), feature);
        }
        return Collections.unmodifiableMap(result);
    }

    /**
     * 批量提取所有上架目的地的内容特征向量，支撑多模态「相似目的地推荐」与温和逆流行度去偏。
     *
     * <p>严禁使用 {@code destination.view_count}（ID 1-6 缺失）与 {@code sum(booking_count)}（会被多线路目的地拉偏），
     * 仅统计每个目的地旗下有效在售线路的 {@code avg(booking_count)} 并做对数归一化。</p>
     *
     * @param activeDestinations 上架目的地列表
     * @param destTagsMap        目的地ID到标签列表的映射
     * @param toursByDest        目的地ID到关联线路的映射（内部仅聚合有效上架线路）
     * @param tourTagsMap        线路ID到标签列表的映射
     * @return {@code destinationId -> DestinationFeature} 不可变映射
     */
    public Map<Long, DestinationFeature> extractDestinationFeatures(List<Destination> activeDestinations,
                                                                    Map<Long, List<Tag>> destTagsMap,
                                                                    Map<Long, List<Tour>> toursByDest,
                                                                    Map<Long, List<Tag>> tourTagsMap) {
        if (activeDestinations == null || activeDestinations.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, List<Tag>> safeDestTagsMap = destTagsMap == null ? Collections.emptyMap() : destTagsMap;
        Map<Long, List<Tour>> safeToursByDest = toursByDest == null ? Collections.emptyMap() : toursByDest;
        Map<Long, List<Tag>> safeTourTagsMap = tourTagsMap == null ? Collections.emptyMap() : tourTagsMap;

        Map<Long, List<String>> rawTagsByDest = new HashMap<>();
        Map<Long, Double> avgBookingByDest = new HashMap<>();
        Map<Long, Double> logAvgBookingByDest = new HashMap<>();
        Map<String, Integer> docFreq = new HashMap<>();
        double ratingSum = 0.0;
        int ratingCount = 0;
        double priceSum = 0.0;
        int priceCount = 0;
        double minLogAvg = Double.POSITIVE_INFINITY;
        double maxLogAvg = Double.NEGATIVE_INFINITY;

        for (Destination dest : activeDestinations) {
            if (dest == null || dest.getId() == null) {
                continue;
            }
            LinkedHashSet<String> merged = new LinkedHashSet<>();
            List<Tag> dTags = safeDestTagsMap.containsKey(dest.getId())
                    ? safeDestTagsMap.get(dest.getId())
                    : dest.getTags();
            collectValidTagNames(merged, dTags);

            // 仅融合该目的地下有效上架线路的玩法标签与 avg(booking_count)
            List<Tour> tours = safeToursByDest.getOrDefault(dest.getId(), Collections.emptyList());
            long bookingSum = 0L;
            int activeTourCount = 0;
            for (Tour tour : tours) {
                if (!isActiveTour(tour)) {
                    continue;
                }
                activeTourCount++;
                bookingSum += Math.max(0, tour.getBookingCount() == null ? 0 : tour.getBookingCount());
                List<Tag> tTags = safeTourTagsMap.containsKey(tour.getId())
                        ? safeTourTagsMap.get(tour.getId())
                        : tour.getTags();
                collectValidTagNames(merged, tTags);
            }

            double avgBooking = activeTourCount > 0 ? (double) bookingSum / activeTourCount : 0.0;
            double logAvg = Math.log1p(Math.max(0.0, avgBooking));
            avgBookingByDest.put(dest.getId(), avgBooking);
            logAvgBookingByDest.put(dest.getId(), logAvg);
            if (activeTourCount > 0) {
                if (logAvg < minLogAvg) {
                    minLogAvg = logAvg;
                }
                if (logAvg > maxLogAvg) {
                    maxLogAvg = logAvg;
                }
            }

            List<String> tagList = new ArrayList<>(merged);
            rawTagsByDest.put(dest.getId(), tagList);
            for (String tag : tagList) {
                docFreq.merge(tag, 1, Integer::sum);
            }
            if (isValidRating(dest.getRating())) {
                ratingSum += dest.getRating().doubleValue();
                ratingCount++;
            }
            if (dest.getPrice() != null && dest.getPrice().doubleValue() > 0.0) {
                priceSum += dest.getPrice().doubleValue();
                priceCount++;
            }
        }

        double globalMeanRating = ratingCount > 0 ? ratingSum / ratingCount : DEFAULT_GLOBAL_RATING;
        double fallbackPrice = priceCount > 0 ? priceSum / priceCount : DEFAULT_FALLBACK_PRICE;
        int corpusSize = Math.max(1, rawTagsByDest.size());
        double logAvgSpan = (Double.isFinite(minLogAvg) && Double.isFinite(maxLogAvg)) ? (maxLogAvg - minLogAvg) : 0.0;

        Map<Long, DestinationFeature> result = new LinkedHashMap<>();
        for (Destination dest : activeDestinations) {
            if (dest == null || dest.getId() == null) {
                continue;
            }
            List<String> tagList = rawTagsByDest.getOrDefault(dest.getId(), Collections.emptyList());
            Map<String, Double> tfidf = buildNormalizedTfIdf(tagList, docFreq, corpusSize);
            double[] seasonalVec = buildSeasonalVector(dest.getBestTime(), tagList, dest.getName(), dest.getDescription());
            double resolvedPrice = (dest.getPrice() != null && dest.getPrice().doubleValue() > 0.0)
                    ? dest.getPrice().doubleValue()
                    : fallbackPrice;
            double price = Math.max(1.0, resolvedPrice);
            int days = resolveDurationDays(null, dest.getDuration());
            double rating = isValidRating(dest.getRating()) ? dest.getRating().doubleValue() : globalMeanRating;
            String province = safeTrim(dest.getProvince());
            String region = PROVINCE_TO_REGION.getOrDefault(province, "");

            double avgBooking = avgBookingByDest.getOrDefault(dest.getId(), 0.0);
            double logAvg = logAvgBookingByDest.getOrDefault(dest.getId(), 0.0);
            // 当目的地间存在有效预订均量差异时做 [0, 1] 归一化；全部相等或无数据时退化为 0.0（不施加偏置）
            double popNorm = (avgBooking > 0.0 && logAvgSpan > EPSILON)
                    ? clamp01((logAvg - minLogAvg) / logAvgSpan)
                    : 0.0;

            result.put(dest.getId(), DestinationFeature.builder()
                    .destinationId(dest.getId())
                    .name(safeTrim(dest.getName()))
                    .province(province)
                    .city(safeTrim(dest.getCity()))
                    .region(region)
                    .tags(Collections.unmodifiableList(tagList))
                    .tagTfIdf(Collections.unmodifiableMap(tfidf))
                    .seasonalVector(seasonalVec)
                    .price(price)
                    .logPrice(Math.log(price))
                    .durationDays(days)
                    .rating(rating)
                    .avgBookingCount(avgBooking)
                    .avgBookingPopularity(popNorm)
                    .build());
        }
        return Collections.unmodifiableMap(result);
    }

    /**
     * 计算两条线路之间的 6 维加权内容相似度（值域 {@code [0, 1]}）。
     *
     * @param a 线路 A 的特征
     * @param b 线路 B 的特征
     * @return 内容相似度，任意输入为空时返回 0
     */
    public double computeTourSimilarity(TourFeature a, TourFeature b) {
        if (a == null || b == null) {
            return 0.0;
        }
        double tagSim = cosineSimilaritySparse(a.getTagTfIdf(), b.getTagTfIdf());
        double geoSim = computeGeoSimilarity(
                a.getDestinationId(), a.getProvince(), a.getRegion(),
                b.getDestinationId(), b.getProvince(), b.getRegion()
        );
        double seasonSim = seasonalMonthJaccard(a.getSeasonalVector(), b.getSeasonalVector());
        double priceSim = computePriceSimilarity(a.getLogPrice(), a.getPriceTier(), b.getLogPrice(), b.getPriceTier());
        double daysSim = gaussianKernel(a.getDurationDays() - b.getDurationDays(), DURATION_SIGMA);
        double groupQualitySim = 0.6 * (1.0 - Math.abs(a.getGroupIntimacyScore() - b.getGroupIntimacyScore()))
                + 0.4 * (1.0 - Math.abs(a.getQualityScore() - b.getQualityScore()));

        return clamp01(W_TAG_TFIDF * tagSim
                + W_GEO * geoSim
                + W_SEASON * seasonSim
                + W_PRICE * priceSim
                + W_DAYS * daysSim
                + W_GROUP_QUALITY * groupQualitySim);
    }

    /**
     * 计算两个目的地之间的多模态内容相似度（标签 TF-IDF 余弦 + 价格高斯核 + 天数高斯核 + 季节月度 Jaccard，值域 {@code [0, 1]}）。
     *
     * <p>去掉大区地理强加权，避免西南大区（5/10 个目的地）形成“中心节点霸榜”。</p>
     *
     * @param a 目的地 A 特征
     * @param b 目的地 B 特征
     * @return 目的地多模态内容相似度
     */
    public double computeDestinationSimilarity(DestinationFeature a, DestinationFeature b) {
        if (a == null || b == null) {
            return 0.0;
        }
        double tagSim = cosineSimilaritySparse(a.getTagTfIdf(), b.getTagTfIdf());
        double priceSim = gaussianKernel(a.getLogPrice() - b.getLogPrice(), PRICE_LOG_SIGMA);
        double daysSim = gaussianKernel(a.getDurationDays() - b.getDurationDays(), DURATION_SIGMA);
        double seasonJaccard = seasonalMonthJaccard(a.getSeasonalVector(), b.getSeasonalVector());

        return clamp01(W_DEST_TAG * tagSim
                + W_DEST_PRICE * priceSim
                + W_DEST_DAYS * daysSim
                + W_DEST_SEASON_JACCARD * seasonJaccard);
    }

    /**
     * 计算相似目的地候选的温和逆流行度去偏系数：{@code 1 / (1 + alpha * avgBookingPopularity)}。
     *
     * <p>仅基于目的地旗下有效在售线路的 {@code avg(booking_count)} 对数归一化值进行温和压制，
     * 防止高预订头部目的地在所有查询中重复霸榜。</p>
     *
     * @param candidate 候选目的地特征
     * @return 逆流行度系数，位于 {@code (0, 1]}
     */
    public double computeDestinationInversePopularityFactor(DestinationFeature candidate) {
        if (candidate == null) {
            return 1.0;
        }
        double popNorm = clamp01(candidate.getAvgBookingPopularity());
        return 1.0 / (1.0 + DEST_INV_POP_ALPHA * popNorm);
    }

    /**
     * 计算指定线路在目标月份的当季适配得分（值域 {@code [0, 1]}）。
     *
     * @param feature 线路特征
     * @param month   月份（1-12）
     * @return 当季适配得分
     */
    public double computeSeasonalScore(TourFeature feature, int month) {
        if (feature == null || feature.getSeasonalVector() == null || feature.getSeasonalVector().length != 12) {
            return 0.5;
        }
        int idx = Math.max(0, Math.min(11, month - 1));
        return clamp01(feature.getSeasonalVector()[idx]);
    }

    /**
     * 计算各在售线路的归一化热度口碑先验得分。
     *
     * <p>彻底规避全 0 脏字段 {@code tour.view_count}，仅融合对数压缩后的预订量
     * {@code ln(1 + max(0, booking_count))} 归一化值（权重 0.60）与贝叶斯平滑评分质量分（权重 0.40）。</p>
     *
     * @param activeTours 上架线路列表
     * @param features    已提取的特征映射
     * @return {@code tourId -> popularityScore [0, 1]}
     */
    public Map<Long, Double> computePopularityScores(List<Tour> activeTours, Map<Long, TourFeature> features) {
        if (activeTours == null || activeTours.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, TourFeature> safeFeatures = features == null ? Collections.emptyMap() : features;
        double maxBookingLog = 0.0;
        for (Tour t : activeTours) {
            if (t == null || t.getId() == null) {
                continue;
            }
            double bLog = Math.log1p(Math.max(0, t.getBookingCount() == null ? 0 : t.getBookingCount()));
            if (bLog > maxBookingLog) {
                maxBookingLog = bLog;
            }
        }
        double fallbackQuality = clamp01((DEFAULT_GLOBAL_RATING - 3.5) / 1.5);
        Map<Long, Double> scores = new HashMap<>();
        for (Tour t : activeTours) {
            if (t == null || t.getId() == null) {
                continue;
            }
            double bLog = Math.log1p(Math.max(0, t.getBookingCount() == null ? 0 : t.getBookingCount()));
            double bNorm = maxBookingLog > EPSILON ? clamp01(bLog / maxBookingLog) : 0.0;
            TourFeature f = safeFeatures.get(t.getId());
            double qNorm = f != null ? clamp01(f.getQualityScore()) : fallbackQuality;
            // 仅基于有效预订对数与贝叶斯评分质量，彻底屏蔽 tour.view_count 脏数据
            scores.put(t.getId(), clamp01(0.60 * bNorm + 0.40 * qNorm));
        }
        return Collections.unmodifiableMap(scores);
    }

    /**
     * 计算各在售线路的编辑部精选得分（结合人工排序 {@code sort_order}、贝叶斯评分、小团亲密度与折扣诚意）。
     *
     * @param activeTours 上架线路列表
     * @param features    已提取的特征映射
     * @return {@code tourId -> featuredScore [0, 1]}
     */
    public Map<Long, Double> computeFeaturedScores(List<Tour> activeTours, Map<Long, TourFeature> features) {
        if (activeTours == null || activeTours.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, TourFeature> safeFeatures = features == null ? Collections.emptyMap() : features;
        int maxOrder = 1;
        for (Tour t : activeTours) {
            if (t != null && t.getSortOrder() != null && t.getSortOrder() > maxOrder) {
                maxOrder = t.getSortOrder();
            }
        }
        Map<Long, Double> scores = new HashMap<>();
        for (Tour t : activeTours) {
            if (t == null || t.getId() == null) {
                continue;
            }
            int order = (t.getSortOrder() == null || t.getSortOrder() <= 0) ? maxOrder : t.getSortOrder();
            double orderNorm = maxOrder <= 1 ? 0.5 : clamp01(1.0 - (double) (order - 1) / (maxOrder - 1));
            TourFeature f = safeFeatures.get(t.getId());
            double qNorm = f != null ? f.getQualityScore() : 0.7;
            double groupNorm = f != null ? f.getGroupIntimacyScore() : 0.5;
            double discountBonus = 0.0;
            if (t.getOriginalPrice() != null && t.getPrice() != null
                    && t.getOriginalPrice().compareTo(t.getPrice()) > 0
                    && t.getOriginalPrice().compareTo(BigDecimal.ZERO) > 0) {
                double ratio = (t.getOriginalPrice().doubleValue() - t.getPrice().doubleValue())
                        / t.getOriginalPrice().doubleValue();
                discountBonus = clamp01(ratio * 2.5);
            }
            scores.put(t.getId(), clamp01(0.45 * orderNorm + 0.30 * qNorm + 0.15 * groupNorm + 0.10 * discountBonus));
        }
        return Collections.unmodifiableMap(scores);
    }

    /**
     * 解析 {@code destination.best_time}、标签与标题生成 12 维季节气候适配向量（索引 0 对应 1 月）。
     *
     * @param bestTime 目的地最佳出游时间描述
     * @param tags     关联标签名列表
     * @param title    标题
     * @param subtitle 副标题或简介
     * @return 长度固定为 12、值域 {@code [0.25, 1.0]} 的适配向量
     */
    public double[] buildSeasonalVector(String bestTime, List<String> tags, String title, String subtitle) {
        double[] vec = new double[12];
        Arrays.fill(vec, 0.25);

        String text = safeTrim(bestTime);
        boolean matchedExplicit = false;

        if (text.contains("全年") || text.contains("四季")) {
            Arrays.fill(vec, 0.85);
            matchedExplicit = true;
        }

        // 解析月份区间，如 "11月-次年4月"、"3月-5月、9月-11月"
        Matcher rangeMatcher = MONTH_RANGE_PATTERN.matcher(text);
        while (rangeMatcher.find()) {
            int start = clampMonth(Integer.parseInt(rangeMatcher.group(1)));
            int end = clampMonth(Integer.parseInt(rangeMatcher.group(2)));
            markMonthRange(vec, start, end, 1.0);
            matchedExplicit = true;
        }

        // 若无区间格式但包含单月，则按单月标注
        if (!matchedExplicit && !text.isEmpty()) {
            Matcher singleMatcher = SINGLE_MONTH_PATTERN.matcher(text);
            while (singleMatcher.find()) {
                int m = clampMonth(Integer.parseInt(singleMatcher.group(1)));
                vec[m - 1] = 1.0;
                matchedExplicit = true;
            }
        }

        // 兜底：若 bestTime 缺失，默认全年温和适配 0.65
        if (!matchedExplicit) {
            Arrays.fill(vec, 0.65);
        } else {
            // 为峰值月份的相邻过渡月补充平季过渡值 0.65，避免边界月份断崖跳变
            double[] smoothed = Arrays.copyOf(vec, 12);
            for (int i = 0; i < 12; i++) {
                if (vec[i] >= 0.99) {
                    int prev = (i + 11) % 12;
                    int next = (i + 1) % 12;
                    if (smoothed[prev] < 0.65) {
                        smoothed[prev] = 0.65;
                    }
                    if (smoothed[next] < 0.65) {
                        smoothed[next] = 0.65;
                    }
                }
            }
            vec = smoothed;
        }

        // 结合标签与标题中的显式季节词做轻量增强
        String combined = String.join(" ", tags == null ? Collections.emptyList() : tags)
                + " " + safeTrim(title) + " " + safeTrim(subtitle);
        if (combined.contains("秋天") || combined.contains("金秋") || combined.contains("彩林")) {
            boostMonths(vec, new int[]{9, 10, 11}, 0.15);
        }
        if (combined.contains("热带") || combined.contains("海滩") || combined.contains("海岛") || combined.contains("避寒")) {
            boostMonths(vec, new int[]{11, 12, 1, 2, 3, 4}, 0.12);
        }
        if (combined.contains("雪山") || combined.contains("冰川") || combined.contains("冬")) {
            boostMonths(vec, new int[]{12, 1, 2}, 0.10);
        }
        if (combined.contains("水乡") || combined.contains("春")) {
            boostMonths(vec, new int[]{3, 4, 5}, 0.10);
        }
        if (combined.contains("避暑") || combined.contains("草原") || combined.contains("夏")) {
            boostMonths(vec, new int[]{6, 7, 8}, 0.10);
        }
        return vec;
    }

    /**
     * 计算去除 +1 底座并带高频泛标签阻尼的 IDF 权重。
     *
     * <p>公式：{@code idf = max(0, ln((N + 1.0) / (df + 0.5)))}；
     * 当 {@code df / N > 0.65}（如覆盖 11/14 条线路的“纯玩团”）时额外乘以 {@code 0.25} 阻尼系数。</p>
     *
     * @param df         包含该标签的文档数
     * @param corpusSize 语料文档总数 N
     * @return 非负 IDF 权重
     */
    public static double computeIdfWeight(int df, int corpusSize) {
        if (corpusSize <= 0 || df <= 0) {
            return 0.0;
        }
        double idf = Math.max(0.0, Math.log((corpusSize + 1.0) / (df + 0.5)));
        if (((double) df / corpusSize) > HIGH_FREQ_TAG_RATIO_THRESHOLD) {
            idf *= HIGH_FREQ_TAG_DAMPING;
        }
        return Double.isFinite(idf) ? idf : 0.0;
    }

    /**
     * 计算贝叶斯平滑评分：{@code R_bayes = (m * C + v * R) / (m + v)}，其中 {@code m = 50}。
     *
     * @param rawRating        实体原始评分
     * @param votes            有效样本量（评论数或折算预订量，负值按 0 处理）
     * @param globalMeanRating 全局有效均值 C
     * @return 平滑后评分
     */
    public static double computeBayesianRating(double rawRating, int votes, double globalMeanRating) {
        double safeC = Double.isFinite(globalMeanRating) && globalMeanRating > 0.0
                ? globalMeanRating
                : DEFAULT_GLOBAL_RATING;
        int safeVotes = Math.max(0, votes);
        double safeR = Double.isFinite(rawRating) && rawRating > 0.0 ? rawRating : safeC;
        return (BAYESIAN_PRIOR_WEIGHT * safeC + safeVotes * safeR) / (BAYESIAN_PRIOR_WEIGHT + safeVotes);
    }

    /**
     * 计算 12 月份季节向量的月度 Jaccard 相似度。
     *
     * <p>优先基于适宜出行峰值月份集合（{@code vec[m] >= 0.80}）计算标准集合 Jaccard
     * {@code |A ∩ B| / |A ∪ B|}，相比带 0.25 底数的余弦相似度更能清晰拉开反季目的地差异；
     * 若任一向量缺少显式峰值月（如缺失 {@code best_time} 的 0.65 平坦兜底向量），自动退化为加权 Jaccard
     * {@code sum(min(a_m, b_m)) / sum(max(a_m, b_m))}，严防除零与 NaN。</p>
     *
     * @param vecA 12 维季节向量 A
     * @param vecB 12 维季节向量 B
     * @return 季节月度 Jaccard 相似度 [0, 1]
     */
    public static double seasonalMonthJaccard(double[] vecA, double[] vecB) {
        if (vecA == null || vecB == null || vecA.length == 0 || vecA.length != vecB.length) {
            return 0.0;
        }
        int peakA = 0;
        int peakB = 0;
        int inter = 0;
        int union = 0;
        for (int i = 0; i < vecA.length; i++) {
            boolean aPeak = Double.isFinite(vecA[i]) && vecA[i] >= SEASON_PEAK_THRESHOLD;
            boolean bPeak = Double.isFinite(vecB[i]) && vecB[i] >= SEASON_PEAK_THRESHOLD;
            if (aPeak) {
                peakA++;
            }
            if (bPeak) {
                peakB++;
            }
            if (aPeak && bPeak) {
                inter++;
            }
            if (aPeak || bPeak) {
                union++;
            }
        }
        if (peakA > 0 && peakB > 0 && union > 0) {
            return clamp01((double) inter / union);
        }
        // 退化为加权（Ruzicka）Jaccard，兼容缺失 best_time 的平坦向量
        double minSum = 0.0;
        double maxSum = 0.0;
        for (int i = 0; i < vecA.length; i++) {
            double a = Double.isFinite(vecA[i]) ? Math.max(0.0, vecA[i]) : 0.0;
            double b = Double.isFinite(vecB[i]) ? Math.max(0.0, vecB[i]) : 0.0;
            minSum += Math.min(a, b);
            maxSum += Math.max(a, b);
        }
        return maxSum > EPSILON ? clamp01(minSum / maxSum) : 0.0;
    }

    /**
     * 将价格映射为预算档位枚举。
     *
     * @param price 价格（元）
     * @return {@code budget} / {@code comfort} / {@code luxury}
     */
    public static String classifyBudgetLevel(double price) {
        if (price < BUDGET_MAX_PRICE) {
            return "budget";
        }
        if (price <= COMFORT_MAX_PRICE) {
            return "comfort";
        }
        return "luxury";
    }

    /**
     * 将预算档位映射为代表性中心价格，用于构造用户内容向量。
     *
     * @param budgetLevel 预算档位
     * @return 代表价格（元），{@code all} 或非法值返回 {@code null}
     */
    public static Double representativePriceForBudget(String budgetLevel) {
        if (budgetLevel == null) {
            return null;
        }
        return switch (budgetLevel.trim().toLowerCase(Locale.ROOT)) {
            case "budget" -> 2100.0;
            case "comfort" -> 3500.0;
            case "luxury" -> 5400.0;
            default -> null;
        };
    }

    /**
     * 将行程天数映射为天数档位枚举。
     *
     * @param days 行程天数
     * @return {@code short}（<=4天）/ {@code medium}（5-6天）/ {@code long}（>=7天）
     */
    public static String classifyDaysRange(int days) {
        if (days <= 4) {
            return "short";
        }
        if (days <= 6) {
            return "medium";
        }
        return "long";
    }

    /**
     * 将天数档位映射为代表性中心天数。
     *
     * @param daysRange 天数档位
     * @return 代表天数，{@code all} 或非法值返回 {@code null}
     */
    public static Double representativeDaysForRange(String daysRange) {
        if (daysRange == null) {
            return null;
        }
        return switch (daysRange.trim().toLowerCase(Locale.ROOT)) {
            case "short" -> 3.5;
            case "medium" -> 5.5;
            case "long" -> 7.5;
            default -> null;
        };
    }

    /**
     * 计算稀疏向量的余弦相似度（向量已 L2 归一化时等价于点积，未归一化时自动除范数，严防除零与 NaN）。
     *
     * @param vecA 稀疏向量 A
     * @param vecB 稀疏向量 B
     * @return 余弦相似度 [0, 1]
     */
    public static double cosineSimilaritySparse(Map<String, Double> vecA, Map<String, Double> vecB) {
        if (vecA == null || vecB == null || vecA.isEmpty() || vecB.isEmpty()) {
            return 0.0;
        }
        Map<String, Double> smaller = vecA.size() <= vecB.size() ? vecA : vecB;
        Map<String, Double> larger = vecA.size() <= vecB.size() ? vecB : vecA;

        double dot = 0.0;
        for (Map.Entry<String, Double> entry : smaller.entrySet()) {
            Double vA = entry.getValue();
            Double vB = larger.get(entry.getKey());
            if (vA != null && vB != null && Double.isFinite(vA) && Double.isFinite(vB)) {
                dot += vA * vB;
            }
        }
        if (dot <= 0.0) {
            return 0.0;
        }
        double normA = 0.0;
        for (Double v : vecA.values()) {
            if (v != null && Double.isFinite(v)) {
                normA += v * v;
            }
        }
        double normB = 0.0;
        for (Double v : vecB.values()) {
            if (v != null && Double.isFinite(v)) {
                normB += v * v;
            }
        }
        if (normA <= EPSILON || normB <= EPSILON) {
            return 0.0;
        }
        return clamp01(dot / (Math.sqrt(normA) * Math.sqrt(normB)));
    }

    /**
     * 计算稠密等长向量的余弦相似度（严防除零与 NaN）。
     *
     * @param a 向量 A
     * @param b 向量 B
     * @return 余弦相似度 [0, 1]
     */
    public static double cosineSimilarityDense(double[] a, double[] b) {
        if (a == null || b == null || a.length == 0 || a.length != b.length) {
            return 0.0;
        }
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            double va = Double.isFinite(a[i]) ? a[i] : 0.0;
            double vb = Double.isFinite(b[i]) ? b[i] : 0.0;
            dot += va * vb;
            normA += va * va;
            normB += vb * vb;
        }
        if (normA <= EPSILON || normB <= EPSILON) {
            return 0.0;
        }
        return clamp01(dot / (Math.sqrt(normA) * Math.sqrt(normB)));
    }

    /**
     * 连续高斯核相似度函数：{@code exp(-(diff^2) / (2 * sigma^2))}，内置非有限值与零带宽防护。
     *
     * @param diff  差值
     * @param sigma 带宽参数（必须大于 0；若 {@code <= 1e-9} 则退化为精确相等指示函数）
     * @return 高斯核相似度 [0, 1]
     */
    public static double gaussianKernel(double diff, double sigma) {
        if (!Double.isFinite(diff)) {
            return 0.0;
        }
        if (!Double.isFinite(sigma) || sigma <= EPSILON) {
            return Math.abs(diff) <= EPSILON ? 1.0 : 0.0;
        }
        return clamp01(Math.exp(-(diff * diff) / (2.0 * sigma * sigma)));
    }

    /**
     * 计算价格维度相似度（0.70 对数连续高斯核 + 0.30 分档一致性）。
     *
     * @param logPriceA 线路/用户 A 的对数价格
     * @param tierA     A 的价格分档
     * @param logPriceB 线路 B 的对数价格
     * @param tierB     B 的价格分档
     * @return 价格相似度 [0, 1]
     */
    public static double computePriceSimilarity(double logPriceA, String tierA, double logPriceB, String tierB) {
        double kernel = gaussianKernel(logPriceA - logPriceB, PRICE_LOG_SIGMA);
        double tierScore = (tierA != null && tierA.equals(tierB)) ? 1.0 : 0.35;
        return clamp01(0.70 * kernel + 0.30 * tierScore);
    }

    /**
     * 计算分层地理相似度：同目的地 1.0，同省 0.65，同大区 0.35，其余 0.0。
     */
    public static double computeGeoSimilarity(Long destIdA, String provA, String regionA,
                                              Long destIdB, String provB, String regionB) {
        if (destIdA != null && destIdA.equals(destIdB)) {
            return 1.0;
        }
        if (provA != null && !provA.isEmpty() && provA.equals(provB)) {
            return 0.65;
        }
        if (regionA != null && !regionA.isEmpty() && regionA.equals(regionB)) {
            return 0.35;
        }
        return 0.0;
    }

    private Map<String, Double> buildNormalizedTfIdf(List<String> tags, Map<String, Integer> docFreq, int corpusSize) {
        if (tags == null || tags.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Double> raw = new LinkedHashMap<>();
        double normSq = 0.0;
        for (String tag : tags) {
            int df = docFreq.getOrDefault(tag, 1);
            double idf = computeIdfWeight(df, corpusSize);
            if (idf > 0.0) {
                raw.put(tag, idf);
                normSq += idf * idf;
            }
        }
        if (normSq <= EPSILON) {
            return Collections.emptyMap();
        }
        double norm = Math.sqrt(normSq);
        Map<String, Double> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, Double> e : raw.entrySet()) {
            normalized.put(e.getKey(), e.getValue() / norm);
        }
        return normalized;
    }

    private void collectValidTagNames(Set<String> target, List<Tag> tags) {
        if (tags == null) {
            return;
        }
        for (Tag t : tags) {
            if (t != null && t.getName() != null && !t.getName().isBlank()) {
                target.add(t.getName().trim());
            }
        }
    }

    private boolean isActiveTour(Tour tour) {
        return tour != null
                && tour.getId() != null
                && Integer.valueOf(1).equals(tour.getStatus())
                && (tour.getIsDeleted() == null || tour.getIsDeleted() == 0);
    }

    private boolean isValidRating(BigDecimal rating) {
        if (rating == null) {
            return false;
        }
        double v = rating.doubleValue();
        return Double.isFinite(v) && v > 0.0 && v <= 5.0;
    }

    private void markMonthRange(double[] vec, int startMonth, int endMonth, double value) {
        if (startMonth <= endMonth) {
            for (int m = startMonth; m <= endMonth; m++) {
                vec[m - 1] = Math.max(vec[m - 1], value);
            }
        } else {
            // 跨年区间，如 11月-次年4月
            for (int m = startMonth; m <= 12; m++) {
                vec[m - 1] = Math.max(vec[m - 1], value);
            }
            for (int m = 1; m <= endMonth; m++) {
                vec[m - 1] = Math.max(vec[m - 1], value);
            }
        }
    }

    private void boostMonths(double[] vec, int[] months, double delta) {
        for (int m : months) {
            int idx = clampMonth(m) - 1;
            vec[idx] = clamp01(vec[idx] + delta);
        }
    }

    private int clampMonth(int m) {
        return Math.max(1, Math.min(12, m));
    }

    private int resolveDurationDays(Integer durationDays, String durationText) {
        if (durationDays != null && durationDays > 0) {
            return durationDays;
        }
        if (durationText != null) {
            Matcher m = NUMBER_PATTERN.matcher(durationText);
            if (m.find()) {
                try {
                    return Math.max(1, Integer.parseInt(m.group(1)));
                } catch (NumberFormatException ignored) {
                    // 忽略异常数字
                }
            }
        }
        return 5;
    }

    private int resolveMaxGroupSize(Integer maxGroupSize, String groupSizeText) {
        if (maxGroupSize != null && maxGroupSize > 0) {
            return maxGroupSize;
        }
        if (groupSizeText != null) {
            Matcher m = NUMBER_PATTERN.matcher(groupSizeText);
            int lastNum = 0;
            while (m.find()) {
                try {
                    lastNum = Integer.parseInt(m.group(1));
                } catch (NumberFormatException ignored) {
                    // 忽略
                }
            }
            if (lastNum > 0) {
                return lastNum;
            }
        }
        return 16;
    }

    private double normalizeGroupSizeIntimacy(int maxGroupSize) {
        if (maxGroupSize <= 8) {
            return 0.95;
        }
        if (maxGroupSize <= 12) {
            return 0.78;
        }
        if (maxGroupSize <= 16) {
            return 0.58;
        }
        if (maxGroupSize <= 25) {
            return 0.35;
        }
        return 0.20;
    }

    private int resolveRatingVotes(Integer reviewCount, Integer bookingCount) {
        if (reviewCount != null && reviewCount > 0) {
            return reviewCount;
        }
        if (bookingCount != null && bookingCount > 0) {
            return bookingCount / 2;
        }
        return 0;
    }

    private static String safeTrim(String text) {
        return text == null ? "" : text.trim();
    }

    /**
     * 将任意双精度数值安全截断到 {@code [0, 1]}，非有限值（NaN/Infinity）统一归零。
     */
    public static double clamp01(double value) {
        if (!Double.isFinite(value)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }

    /**
     * 线路 6 维归一化内容特征不可变快照。
     */
    @Getter
    @Builder
    public static class TourFeature {
        private final Long tourId;
        private final Long destinationId;
        private final String destinationName;
        private final String province;
        private final String city;
        private final String region;
        private final List<String> tags;
        private final Map<String, Double> tagTfIdf;
        private final double[] seasonalVector;
        private final double price;
        private final double logPrice;
        private final String priceTier;
        private final int durationDays;
        private final String daysTier;
        private final int maxGroupSize;
        private final double groupIntimacyScore;
        private final double bayesianRating;
        private final double qualityScore;
    }

    /**
     * 目的地多模态内容特征不可变快照，用于相似目的地推荐与温和逆流行度去偏。
     */
    @Getter
    @Builder
    public static class DestinationFeature {
        private final Long destinationId;
        private final String name;
        private final String province;
        private final String city;
        private final String region;
        private final List<String> tags;
        private final Map<String, Double> tagTfIdf;
        private final double[] seasonalVector;
        private final double price;
        private final double logPrice;
        private final int durationDays;
        private final double rating;
        /** 该目的地旗下有效在售线路的平均预订量 avg(booking_count) */
        private final double avgBookingCount;
        /** 基于 ln(1 + avgBookingCount) 归一化后的相对流行度 [0, 1]，用于逆流行度去偏 */
        private final double avgBookingPopularity;
    }
}
