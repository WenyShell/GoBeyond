package com.yviang.gobeyond.recommend.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.entity.Inquiry;
import com.yviang.gobeyond.entity.Order;
import com.yviang.gobeyond.entity.UserBehaviorLog;
import com.yviang.gobeyond.entity.UserFavorite;
import com.yviang.gobeyond.recommend.dto.RecommendQuery;
import com.yviang.gobeyond.recommend.dto.UserProfileSummaryVO;
import com.yviang.gobeyond.recommend.dto.UserTravelPreferencesDTO;
import lombok.Builder;
import lombok.Getter;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 多源隐式与显式用户画像构建器。
 *
 * <p>本组件无状态、线程安全，负责融合以下 5 类信号生成统一的用户画像（{@link UserProfile}）以及
 * 全站交互矩阵（供 {@link ItemCfEngine} 使用）：</p>
 * <ul>
 *   <li>显式偏好：{@code user.preferences} JSON；</li>
 *   <li>显式收藏：{@code user_favorite}（权重 3.0，半衰期 45 天，衰减下限 0.15）；</li>
 *   <li>埋点行为：{@code user_behavior_log}（{@code view/browse=1.0}、{@code click_rec=1.2}、
 *       {@code search=1.5} 半衰期 14 天/下限 0.05；{@code compare=2.0}、{@code favorite=3.0}、
 *       {@code inquiry/consult=4.0} 半衰期 45 天/下限 0.15；{@code order/booking=5.5} 半衰期 120 天/下限 0.25）；</li>
 *   <li>存量有效订单：{@code orders}（严格仅采纳 {@code status IN (1, 2, 3)}，
 *       彻底排除待付款 0、已取消 4、已退款 5，权重 5.0~6.0，半衰期 120 天，衰减下限 0.25；
 *       保留有效订单对用户画像特征的正向贡献，同时记录 {@code bookedTourIds} 供排序输出阶段降权）；</li>
 *   <li>存量咨询：{@code inquiry}（正则解析 {@code [source=tour_detail id=N]}，权重 4.0，半衰期 45 天，下限 0.15）。</li>
 * </ul>
 */
@Component
public class ImplicitFeedbackProfiler {

    /** 行为基础权重定义（按意向强弱阶梯递增） */
    public static final double WEIGHT_VIEW = 1.0;
    public static final double WEIGHT_CLICK_REC = 1.2;
    public static final double WEIGHT_SEARCH = 1.5;
    public static final double WEIGHT_COMPARE = 2.0;
    public static final double WEIGHT_FAVORITE = 3.0;
    public static final double WEIGHT_INQUIRY = 4.0;
    public static final double WEIGHT_ORDER_PAID = 5.0;
    public static final double WEIGHT_ORDER_CONFIRMED = 5.5;
    public static final double WEIGHT_ORDER_COMPLETED = 6.0;

    /**
     * 分层时间衰减半衰期（天）：
     * 浏览类瞬时兴趣衰减最快(14天)；收藏/咨询/对比中期决策意向衰减居中(45天)；
     * 有效订单代表长期旅行消费偏好，半衰期设为 120 天以保留跨季偏好记忆。
     */
    public static final double HALF_LIFE_BROWSE_DAYS = 14.0;
    public static final double HALF_LIFE_INTENT_DAYS = 45.0;
    public static final double HALF_LIFE_ORDER_DAYS = 120.0;

    /**
     * 分层时间衰减下限 floor：
     * 公式为 {@code max(floor, 0.5 ^ (max(0, deltaDays) / halfLifeDays))}，
     * 防止老用户高价值历史订单或收藏在跨季后衰减归零导致画像退化为冷启动。
     */
    public static final double DECAY_FLOOR_BROWSE = 0.05;
    public static final double DECAY_FLOOR_INTENT = 0.15;
    public static final double DECAY_FLOOR_ORDER = 0.25;

    private static final Pattern TOUR_SOURCE_PATTERN = Pattern.compile("\\[source=tour_detail\\s+id=(\\d+)\\]");
    private static final Pattern DEST_SOURCE_PATTERN = Pattern.compile("\\[source=destination_detail\\s+id=(\\d+)\\]");
    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * 计算带衰减下限保护的指数时间衰减系数：
     * {@code max(floor, 0.5 ^ (max(0, deltaDays) / halfLifeDays))}。
     *
     * @param eventTime    事件发生时间（为空时返回 1.0）
     * @param referenceNow 当前参考时间（为空时返回 1.0）
     * @param halfLifeDays 半衰期（天，非正数时返回 1.0）
     * @param floor        衰减下限 [0, 1]
     * @return 衰减系数，位于 {@code [floor, 1.0]}
     */
    public static double timeDecay(LocalDateTime eventTime, LocalDateTime referenceNow,
                                   double halfLifeDays, double floor) {
        double safeFloor = Double.isFinite(floor) ? Math.max(0.0, Math.min(1.0, floor)) : 0.0;
        if (eventTime == null || referenceNow == null || !Double.isFinite(halfLifeDays) || halfLifeDays <= 0.0) {
            return 1.0;
        }
        long seconds = Duration.between(eventTime, referenceNow).getSeconds();
        if (seconds <= 0L) {
            return 1.0;
        }
        double deltaDays = seconds / 86400.0;
        double decayed = Math.pow(0.5, deltaDays / halfLifeDays);
        if (!Double.isFinite(decayed)) {
            return safeFloor;
        }
        return Math.max(safeFloor, Math.min(1.0, decayed));
    }

    /**
     * 计算无下限的基础指数时间衰减系数：{@code 0.5 ^ (max(0, deltaDays) / halfLifeDays)}。
     *
     * @param eventTime    事件发生时间（为空时返回 1.0）
     * @param referenceNow 当前参考时间
     * @param halfLifeDays 半衰期（天）
     * @return 衰减系数，位于 {@code (0, 1]}
     */
    public static double timeDecay(LocalDateTime eventTime, LocalDateTime referenceNow, double halfLifeDays) {
        return timeDecay(eventTime, referenceNow, halfLifeDays, 0.0);
    }

    /**
     * 按行为类型自动匹配半衰期与衰减下限并计算时间衰减系数。
     *
     * @param eventTime    事件时间
     * @param referenceNow 当前参考时间
     * @param actionType   行为类型
     * @return 衰减系数
     */
    public static double timeDecayForAction(LocalDateTime eventTime, LocalDateTime referenceNow, String actionType) {
        return timeDecay(eventTime, referenceNow, halfLifeForAction(actionType), decayFloorForAction(actionType));
    }

    /**
     * 解析咨询内容中的 {@code [source=tour_detail id=N]} 线路ID。
     *
     * @param content 咨询文本
     * @return 线路ID，未命中返回 {@code null}
     */
    public static Long extractTourIdFromInquiry(String content) {
        if (content == null || content.isEmpty()) {
            return null;
        }
        Matcher m = TOUR_SOURCE_PATTERN.matcher(content);
        if (m.find()) {
            try {
                return Long.parseLong(m.group(1));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /**
     * 解析咨询内容中的 {@code [source=destination_detail id=N]} 目的地ID。
     *
     * @param content 咨询文本
     * @return 目的地ID，未命中返回 {@code null}
     */
    public static Long extractDestinationIdFromInquiry(String content) {
        if (content == null || content.isEmpty()) {
            return null;
        }
        Matcher m = DEST_SOURCE_PATTERN.matcher(content);
        if (m.find()) {
            try {
                return Long.parseLong(m.group(1));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /**
     * 根据行为类型返回标准基础权重。
     *
     * @param actionType 行为类型
     * @return 基础权重
     */
    public static double baseWeightForAction(String actionType) {
        if (actionType == null) {
            return WEIGHT_VIEW;
        }
        return switch (actionType.trim().toLowerCase(Locale.ROOT)) {
            case "view", "browse" -> WEIGHT_VIEW;
            case "click_rec" -> WEIGHT_CLICK_REC;
            case "search" -> WEIGHT_SEARCH;
            case "compare" -> WEIGHT_COMPARE;
            case "favorite" -> WEIGHT_FAVORITE;
            case "inquiry", "consult" -> WEIGHT_INQUIRY;
            case "order", "booking" -> WEIGHT_ORDER_CONFIRMED;
            default -> WEIGHT_VIEW;
        };
    }

    /**
     * 根据行为类型返回指数衰减半衰期（天）：浏览 14 天 / 意向 45 天 / 订单 120 天。
     *
     * @param actionType 行为类型
     * @return 半衰期天数
     */
    public static double halfLifeForAction(String actionType) {
        if (actionType == null) {
            return HALF_LIFE_BROWSE_DAYS;
        }
        return switch (actionType.trim().toLowerCase(Locale.ROOT)) {
            case "favorite", "inquiry", "consult", "compare" -> HALF_LIFE_INTENT_DAYS;
            case "order", "booking" -> HALF_LIFE_ORDER_DAYS;
            default -> HALF_LIFE_BROWSE_DAYS;
        };
    }

    /**
     * 根据行为类型返回指数衰减下限 floor：浏览 0.05 / 意向 0.15 / 订单 0.25。
     *
     * @param actionType 行为类型
     * @return 衰减下限 [0, 1]
     */
    public static double decayFloorForAction(String actionType) {
        if (actionType == null) {
            return DECAY_FLOOR_BROWSE;
        }
        return switch (actionType.trim().toLowerCase(Locale.ROOT)) {
            case "favorite", "inquiry", "consult", "compare" -> DECAY_FLOOR_INTENT;
            case "order", "booking" -> DECAY_FLOOR_ORDER;
            default -> DECAY_FLOOR_BROWSE;
        };
    }

    /**
     * 汇总全站所有登录用户与匿名访客对线路的加权交互矩阵，供 {@link ItemCfEngine} 计算物品共现相似度。
     *
     * <p>严格过滤取消/退款/待付款订单（status 0/4/5），确保其绝不产生正向交互信号。</p>
     *
     * @param orders       有效订单列表（内部再次防御性校验 {@code status IN (1, 2, 3)}）
     * @param inquiries    用户咨询列表
     * @param favorites    全量收藏列表
     * @param behaviorLogs 行为日志列表
     * @param referenceNow 参考时间
     * @return {@code actorKey -> (tourId -> decayedWeight)} 交互矩阵
     */
    public Map<String, Map<Long, Double>> buildGlobalTourInteractionMatrix(List<Order> orders,
                                                                           List<Inquiry> inquiries,
                                                                           List<UserFavorite> favorites,
                                                                           List<UserBehaviorLog> behaviorLogs,
                                                                           LocalDateTime referenceNow) {
        Map<String, Map<Long, Double>> matrix = new HashMap<>();

        // 1. 有效订单（严格仅认 status 1-已付款 / 2-已确认 / 3-已完成，彻底排除 0-待付款 / 4-已取消 / 5-已退款）
        if (orders != null) {
            for (Order order : orders) {
                if (order == null || order.getUserId() == null || order.getTourId() == null) {
                    continue;
                }
                double orderWeight = resolveValidOrderWeight(order.getStatus());
                if (orderWeight <= 0.0) {
                    continue;
                }
                double decayed = orderWeight * timeDecay(
                        order.getCreateTime(), referenceNow, HALF_LIFE_ORDER_DAYS, DECAY_FLOOR_ORDER
                );
                addMatrixWeight(matrix, userActorKey(order.getUserId()), order.getTourId(), decayed);
            }
        }

        // 2. 存量咨询（解析 [source=tour_detail id=N]）
        if (inquiries != null) {
            for (Inquiry inquiry : inquiries) {
                if (inquiry == null || inquiry.getUserId() == null) {
                    continue;
                }
                Long tourId = extractTourIdFromInquiry(inquiry.getContent());
                if (tourId != null) {
                    double decayed = WEIGHT_INQUIRY * timeDecay(
                            inquiry.getCreateTime(), referenceNow, HALF_LIFE_INTENT_DAYS, DECAY_FLOOR_INTENT
                    );
                    addMatrixWeight(matrix, userActorKey(inquiry.getUserId()), tourId, decayed);
                }
            }
        }

        // 3. 当前有效收藏（user_favorite 中 target_type = 'tour'）
        Set<String> activeFavoritePairs = new HashSet<>();
        if (favorites != null) {
            for (UserFavorite fav : favorites) {
                if (fav == null || fav.getUserId() == null || fav.getTargetId() == null) {
                    continue;
                }
                if (!"tour".equalsIgnoreCase(fav.getTargetType())) {
                    continue;
                }
                String actor = userActorKey(fav.getUserId());
                activeFavoritePairs.add(actor + "#" + fav.getTargetId());
                double decayed = WEIGHT_FAVORITE * timeDecay(
                        fav.getCreateTime(), referenceNow, HALF_LIFE_INTENT_DAYS, DECAY_FLOOR_INTENT
                );
                addMatrixWeight(matrix, actor, fav.getTargetId(), decayed);
            }
        }

        // 4. 行为日志（view/click_rec/compare 等；若已在 user_favorite 中则跳过重复 favorite 加权）
        if (behaviorLogs != null) {
            for (UserBehaviorLog log : behaviorLogs) {
                if (log == null || log.getTargetId() == null || log.getTargetId() <= 0) {
                    continue;
                }
                if (!"tour".equalsIgnoreCase(log.getTargetType())) {
                    continue;
                }
                String action = log.getActionType() == null ? "" : log.getActionType().trim().toLowerCase(Locale.ROOT);
                if ("unfavorite".equals(action)) {
                    continue;
                }
                String actor = resolveActorKey(log.getUserId(), log.getVisitorId());
                if (actor == null) {
                    continue;
                }
                if ("favorite".equals(action) && activeFavoritePairs.contains(actor + "#" + log.getTargetId())) {
                    continue;
                }
                double base = baseWeightForAction(action);
                double decayed = base * timeDecayForAction(log.getCreateTime(), referenceNow, action);
                addMatrixWeight(matrix, actor, log.getTargetId(), decayed);
            }
        }

        return matrix;
    }

    /**
     * 为单个请求主体（登录用户或匿名访客）构建完整画像，融合长期行为、显式偏好与本次会话临时筛选参数。
     *
     * @param userId        登录用户ID（匿名时为 {@code null}）
     * @param visitorId     匿名访客ID（可选）
     * @param explicitPrefs 用户显式旅行偏好（匿名或未设置时为 {@code null}）
     * @param sessionQuery  本次推荐查询对象（可携带会话级标签/预算/天数过滤偏好）
     * @param orders        全量或该用户的订单列表（内部严格过滤 0/4/5 状态）
     * @param inquiries     全量或该用户的咨询列表
     * @param favorites     全量或该用户的收藏列表
     * @param behaviorLogs  全量或该主体的行为日志列表
     * @param tourFeatures  所有在售线路内容特征
     * @param destFeatures  所有上架目的地内容特征
     * @param referenceNow  当前参考时间
     * @return 构建完成的用户画像对象
     */
    public UserProfile buildUserProfile(Long userId,
                                        String visitorId,
                                        UserTravelPreferencesDTO explicitPrefs,
                                        RecommendQuery sessionQuery,
                                        List<Order> orders,
                                        List<Inquiry> inquiries,
                                        List<UserFavorite> favorites,
                                        List<UserBehaviorLog> behaviorLogs,
                                        Map<Long, TourFeatureExtractor.TourFeature> tourFeatures,
                                        Map<Long, TourFeatureExtractor.DestinationFeature> destFeatures,
                                        LocalDateTime referenceNow) {
        Map<Long, TourFeatureExtractor.TourFeature> safeTourFeatures =
                tourFeatures == null ? Collections.emptyMap() : tourFeatures;
        Map<Long, TourFeatureExtractor.DestinationFeature> safeDestFeatures =
                destFeatures == null ? Collections.emptyMap() : destFeatures;

        String normalizedVisitorId = normalizeVisitorId(visitorId);
        Map<Long, Double> tourWeights = new HashMap<>();
        Map<Long, String> tourPrimaryAction = new HashMap<>();
        Map<Long, Double> destWeights = new HashMap<>();
        Set<Long> bookedTourIds = new HashSet<>();
        Set<Long> favoritedTourIds = new HashSet<>();
        Set<String> interactionEvents = new HashSet<>();
        List<String> searchKeywords = new ArrayList<>();

        // 1. 融合有效订单（仅 status IN (1, 2, 3)，4-已取消与 5-已退款严格不产生正向反馈）
        if (userId != null && orders != null) {
            for (Order order : orders) {
                if (order == null || !userId.equals(order.getUserId()) || order.getTourId() == null) {
                    continue;
                }
                double w = resolveValidOrderWeight(order.getStatus());
                if (w <= 0.0) {
                    continue;
                }
                bookedTourIds.add(order.getTourId());
                double decayed = w * timeDecay(
                        order.getCreateTime(), referenceNow, HALF_LIFE_ORDER_DAYS, DECAY_FLOOR_ORDER
                );
                // 保留有效订单对用户画像特征的正向贡献（同线降权仅在最终排序输出阶段生效）
                tourWeights.merge(order.getTourId(), decayed, Double::sum);
                promotePrimaryAction(tourPrimaryAction, order.getTourId(), "order");
                interactionEvents.add("order:" + order.getTourId());
            }
        }

        // 2. 融合存量咨询（[source=tour_detail id=N] / [source=destination_detail id=N] / destination 名称）
        if (userId != null && inquiries != null) {
            for (Inquiry inq : inquiries) {
                if (inq == null || !userId.equals(inq.getUserId())) {
                    continue;
                }
                double decay = timeDecay(
                        inq.getCreateTime(), referenceNow, HALF_LIFE_INTENT_DAYS, DECAY_FLOOR_INTENT
                );
                Long tourId = extractTourIdFromInquiry(inq.getContent());
                if (tourId != null) {
                    tourWeights.merge(tourId, WEIGHT_INQUIRY * decay, Double::sum);
                    promotePrimaryAction(tourPrimaryAction, tourId, "inquiry");
                    interactionEvents.add("inquiry_tour:" + tourId);
                }
                Long destId = extractDestinationIdFromInquiry(inq.getContent());
                if (destId != null) {
                    destWeights.merge(destId, WEIGHT_INQUIRY * 0.85 * decay, Double::sum);
                    interactionEvents.add("inquiry_dest:" + destId);
                } else if (inq.getDestination() != null && !inq.getDestination().isBlank()) {
                    for (TourFeatureExtractor.DestinationFeature df : safeDestFeatures.values()) {
                        if (df.getName() != null && !df.getName().isEmpty()
                                && inq.getDestination().contains(df.getName())) {
                            destWeights.merge(df.getDestinationId(), WEIGHT_INQUIRY * 0.6 * decay, Double::sum);
                        }
                    }
                }
            }
        }

        // 3. 融合有效收藏
        if (userId != null && favorites != null) {
            for (UserFavorite fav : favorites) {
                if (fav == null || !userId.equals(fav.getUserId()) || fav.getTargetId() == null) {
                    continue;
                }
                double decay = timeDecay(
                        fav.getCreateTime(), referenceNow, HALF_LIFE_INTENT_DAYS, DECAY_FLOOR_INTENT
                );
                if ("tour".equalsIgnoreCase(fav.getTargetType())) {
                    favoritedTourIds.add(fav.getTargetId());
                    tourWeights.merge(fav.getTargetId(), WEIGHT_FAVORITE * decay, Double::sum);
                    promotePrimaryAction(tourPrimaryAction, fav.getTargetId(), "favorite");
                    interactionEvents.add("fav_tour:" + fav.getTargetId());
                } else if ("destination".equalsIgnoreCase(fav.getTargetType())) {
                    destWeights.merge(fav.getTargetId(), WEIGHT_FAVORITE * 0.85 * decay, Double::sum);
                    interactionEvents.add("fav_dest:" + fav.getTargetId());
                }
            }
        }

        // 4. 融合埋点行为日志（登录用户按 userId 匹配，同时若携带 visitorId 则兼容尚未合并的当次会话行为）
        if (behaviorLogs != null) {
            for (UserBehaviorLog log : behaviorLogs) {
                if (log == null) {
                    continue;
                }
                boolean matchUser = userId != null && userId.equals(log.getUserId());
                boolean matchVisitor = normalizedVisitorId != null
                        && log.getUserId() == null
                        && normalizedVisitorId.equals(log.getVisitorId());
                if (!matchUser && !matchVisitor) {
                    continue;
                }
                String action = log.getActionType() == null ? "" : log.getActionType().trim().toLowerCase(Locale.ROOT);
                if ("unfavorite".equals(action)) {
                    continue;
                }
                double decay = timeDecayForAction(log.getCreateTime(), referenceNow, action);
                double w = baseWeightForAction(action) * decay;

                if ("tour".equalsIgnoreCase(log.getTargetType()) && log.getTargetId() != null && log.getTargetId() > 0) {
                    if ("favorite".equals(action) && favoritedTourIds.contains(log.getTargetId())) {
                        continue;
                    }
                    tourWeights.merge(log.getTargetId(), w, Double::sum);
                    promotePrimaryAction(tourPrimaryAction, log.getTargetId(), action);
                    interactionEvents.add(action + "_tour:" + log.getTargetId());
                } else if ("destination".equalsIgnoreCase(log.getTargetType()) && log.getTargetId() != null && log.getTargetId() > 0) {
                    destWeights.merge(log.getTargetId(), w * 0.8, Double::sum);
                    interactionEvents.add(action + "_dest:" + log.getTargetId());
                } else if ("search".equalsIgnoreCase(action) || "search".equalsIgnoreCase(log.getTargetType())) {
                    String kw = extractSearchKeyword(log.getMetadata());
                    if (kw != null && !kw.isBlank()) {
                        searchKeywords.add(kw);
                        interactionEvents.add("search:" + kw);
                    }
                }
            }
        }

        // 5. 聚合内容偏好向量（标签 TF-IDF、价格/天数加权均值、季节偏好）
        Map<String, Double> tagWeights = new HashMap<>();
        double priceWeightedSum = 0.0;
        double priceWeightTotal = 0.0;
        double daysWeightedSum = 0.0;
        double daysWeightTotal = 0.0;
        double[] seasonPref = new double[12];
        double seasonWeightTotal = 0.0;

        for (Map.Entry<Long, Double> entry : tourWeights.entrySet()) {
            TourFeatureExtractor.TourFeature tf = safeTourFeatures.get(entry.getKey());
            if (tf == null || entry.getValue() == null || entry.getValue() <= 0.0) {
                continue;
            }
            double w = entry.getValue();
            for (Map.Entry<String, Double> tagEntry : tf.getTagTfIdf().entrySet()) {
                tagWeights.merge(tagEntry.getKey(), w * tagEntry.getValue(), Double::sum);
            }
            if (tf.getDestinationId() != null) {
                destWeights.merge(tf.getDestinationId(), w * 0.45, Double::sum);
            }
            priceWeightedSum += w * tf.getLogPrice();
            priceWeightTotal += w;
            daysWeightedSum += w * tf.getDurationDays();
            daysWeightTotal += w;
            double[] sv = tf.getSeasonalVector();
            if (sv != null && sv.length == 12) {
                for (int m = 0; m < 12; m++) {
                    seasonPref[m] += w * sv[m];
                }
                seasonWeightTotal += w;
            }
        }

        // 融合目的地偏好标签
        for (Map.Entry<Long, Double> entry : destWeights.entrySet()) {
            TourFeatureExtractor.DestinationFeature df = safeDestFeatures.get(entry.getKey());
            if (df == null || entry.getValue() == null || entry.getValue() <= 0.0) {
                continue;
            }
            double w = entry.getValue();
            for (Map.Entry<String, Double> tagEntry : df.getTagTfIdf().entrySet()) {
                tagWeights.merge(tagEntry.getKey(), w * 0.65 * tagEntry.getValue(), Double::sum);
            }
        }

        // 融合搜索关键词命中已有标签
        if (!searchKeywords.isEmpty()) {
            Set<String> allKnownTags = collectAllKnownTags(safeTourFeatures, safeDestFeatures);
            for (String kw : searchKeywords) {
                for (String knownTag : allKnownTags) {
                    if (kw.contains(knownTag) || knownTag.contains(kw)) {
                        tagWeights.merge(knownTag, WEIGHT_SEARCH, Double::sum);
                    }
                }
            }
        }

        // 6. 融合显式偏好（user.preferences）与本次会话临时筛选参数（权重显著，确保所选即所见）
        boolean hasExplicitPrefs = explicitPrefs != null && !explicitPrefs.isEffectivelyEmpty();
        Set<String> explicitTagSet = new LinkedHashSet<>();
        String resolvedBudget = null;
        String resolvedDays = null;

        if (hasExplicitPrefs) {
            if (explicitPrefs.getPreferredTags() != null) {
                for (String tag : explicitPrefs.getPreferredTags()) {
                    if (tag != null && !tag.isBlank()) {
                        String trimmed = tag.trim();
                        explicitTagSet.add(trimmed);
                        tagWeights.merge(trimmed, 4.5, Double::sum);
                    }
                }
            }
            if (explicitPrefs.getTravelStyles() != null) {
                for (String style : explicitPrefs.getTravelStyles()) {
                    if (style != null && !style.isBlank()) {
                        String trimmed = style.trim();
                        explicitTagSet.add(trimmed);
                        tagWeights.merge(trimmed, 4.0, Double::sum);
                    }
                }
            }
            if (explicitPrefs.getBudgetLevel() != null && !"all".equalsIgnoreCase(explicitPrefs.getBudgetLevel())) {
                resolvedBudget = explicitPrefs.getBudgetLevel().trim().toLowerCase(Locale.ROOT);
                Double repPrice = TourFeatureExtractor.representativePriceForBudget(resolvedBudget);
                if (repPrice != null) {
                    priceWeightedSum += 6.0 * Math.log(repPrice);
                    priceWeightTotal += 6.0;
                }
            }
            if (explicitPrefs.getDaysRange() != null && !"all".equalsIgnoreCase(explicitPrefs.getDaysRange())) {
                resolvedDays = explicitPrefs.getDaysRange().trim().toLowerCase(Locale.ROOT);
                Double repDays = TourFeatureExtractor.representativeDaysForRange(resolvedDays);
                if (repDays != null) {
                    daysWeightedSum += 6.0 * repDays;
                    daysWeightTotal += 6.0;
                }
            }
            if (explicitPrefs.getPreferredSeasons() != null) {
                for (String season : explicitPrefs.getPreferredSeasons()) {
                    applySeasonPreference(seasonPref, season, 3.0);
                    seasonWeightTotal += 3.0;
                }
            }
        }

        boolean hasSessionFilters = sessionQuery != null && sessionQuery.hasSessionPreferenceFilters();
        if (hasSessionFilters) {
            if (sessionQuery.getTags() != null) {
                for (String tag : sessionQuery.getTags()) {
                    if (tag != null && !tag.isBlank()) {
                        String trimmed = tag.trim();
                        explicitTagSet.add(trimmed);
                        tagWeights.merge(trimmed, 5.0, Double::sum);
                    }
                }
            }
            if (sessionQuery.getTravelStyles() != null) {
                for (String style : sessionQuery.getTravelStyles()) {
                    if (style != null && !style.isBlank()) {
                        String trimmed = style.trim();
                        explicitTagSet.add(trimmed);
                        tagWeights.merge(trimmed, 4.5, Double::sum);
                    }
                }
            }
            if (sessionQuery.getBudgetLevel() != null && !"all".equalsIgnoreCase(sessionQuery.getBudgetLevel())) {
                resolvedBudget = sessionQuery.getBudgetLevel().trim().toLowerCase(Locale.ROOT);
                Double repPrice = TourFeatureExtractor.representativePriceForBudget(resolvedBudget);
                if (repPrice != null) {
                    priceWeightedSum += 7.0 * Math.log(repPrice);
                    priceWeightTotal += 7.0;
                }
            }
            if (sessionQuery.getDaysRange() != null && !"all".equalsIgnoreCase(sessionQuery.getDaysRange())) {
                resolvedDays = sessionQuery.getDaysRange().trim().toLowerCase(Locale.ROOT);
                Double repDays = TourFeatureExtractor.representativeDaysForRange(resolvedDays);
                if (repDays != null) {
                    daysWeightedSum += 7.0 * repDays;
                    daysWeightTotal += 7.0;
                }
            }
        }

        // L2 归一化用户标签向量
        Map<String, Double> normalizedTagVec = normalizeSparseVector(tagWeights);

        Double preferredLogPrice = priceWeightTotal > 0.0 ? priceWeightedSum / priceWeightTotal : null;
        if (resolvedBudget == null && preferredLogPrice != null) {
            resolvedBudget = TourFeatureExtractor.classifyBudgetLevel(Math.exp(preferredLogPrice));
        }

        Double preferredDays = daysWeightTotal > 0.0 ? daysWeightedSum / daysWeightTotal : null;
        if (resolvedDays == null && preferredDays != null) {
            resolvedDays = TourFeatureExtractor.classifyDaysRange((int) Math.round(preferredDays));
        }

        if (seasonWeightTotal > 0.0) {
            for (int m = 0; m < 12; m++) {
                seasonPref[m] = seasonPref[m] / seasonWeightTotal;
            }
        } else {
            seasonPref = null;
        }

        List<String> topTags = tagWeights.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(5)
                .map(Map.Entry::getKey)
                .toList();

        int effectiveInteractionCount = interactionEvents.size();
        String profileMode = resolveProfileMode(effectiveInteractionCount, hasExplicitPrefs);

        return UserProfile.builder()
                .userId(userId)
                .visitorId(normalizedVisitorId)
                .actorKey(resolveActorKey(userId, normalizedVisitorId))
                .mode(profileMode)
                .effectiveInteractionCount(effectiveInteractionCount)
                .hasExplicitPreferences(hasExplicitPrefs)
                .hasSessionFilters(hasSessionFilters)
                .tourInteractionWeights(Collections.unmodifiableMap(tourWeights))
                .tourPrimaryAction(Collections.unmodifiableMap(tourPrimaryAction))
                .destinationWeights(Collections.unmodifiableMap(destWeights))
                .bookedTourIds(Collections.unmodifiableSet(bookedTourIds))
                .favoritedTourIds(Collections.unmodifiableSet(favoritedTourIds))
                .tagVector(Collections.unmodifiableMap(normalizedTagVec))
                .explicitTagSet(Collections.unmodifiableSet(explicitTagSet))
                .topTags(topTags)
                .preferredLogPrice(preferredLogPrice)
                .preferredBudgetLevel(resolvedBudget != null ? resolvedBudget : "all")
                .preferredDays(preferredDays)
                .preferredDaysRange(resolvedDays != null ? resolvedDays : "all")
                .preferredSeasonalVector(seasonPref)
                .build();
    }

    /**
     * 将内部 {@link UserProfile} 转换为面向前端与 AI 工具的轻量画像摘要 VO。
     *
     * @param profile 内部用户画像
     * @return 画像摘要视图对象
     */
    public UserProfileSummaryVO toProfileSummary(UserProfile profile) {
        if (profile == null) {
            return UserProfileSummaryVO.builder()
                    .mode("cold")
                    .topTags(Collections.emptyList())
                    .budgetLevel("all")
                    .daysRange("all")
                    .behaviorCount(0)
                    .hasExplicitPreferences(false)
                    .build();
        }
        return UserProfileSummaryVO.builder()
                .mode(profile.getMode())
                .topTags(profile.getTopTags())
                .budgetLevel(profile.getPreferredBudgetLevel())
                .daysRange(profile.getPreferredDaysRange())
                .behaviorCount(profile.getEffectiveInteractionCount())
                .hasExplicitPreferences(profile.isHasExplicitPreferences())
                .build();
    }

    /**
     * 按订单状态码映射有效正向权重：仅 {@code 1-已付款 / 2-已确认 / 3-已完成} 生效，
     * {@code 0-待付款 / 4-已取消 / 5-已退款} 及未知状态一律返回 {@code 0.0}，杜绝取消/退款单产生正反馈。
     *
     * @param status 订单状态码
     * @return 正向权重（0 表示忽略该订单）
     */
    public static double resolveValidOrderWeight(Integer status) {
        if (status == null) {
            return 0.0;
        }
        return switch (status) {
            case 1 -> WEIGHT_ORDER_PAID;
            case 2 -> WEIGHT_ORDER_CONFIRMED;
            case 3 -> WEIGHT_ORDER_COMPLETED;
            default -> 0.0;
        };
    }

    /**
     * 生成协同过滤矩阵主体键：登录用户为 {@code u:<id>}，匿名访客为 {@code v:<visitorId>}。
     */
    public static String resolveActorKey(Long userId, String visitorId) {
        if (userId != null) {
            return userActorKey(userId);
        }
        String normalized = normalizeVisitorId(visitorId);
        return normalized != null ? "v:" + normalized : null;
    }

    public static String userActorKey(Long userId) {
        return "u:" + userId;
    }

    private static String normalizeVisitorId(String visitorId) {
        if (visitorId == null) {
            return null;
        }
        String trimmed = visitorId.trim();
        if (trimmed.isEmpty() || trimmed.length() > 64) {
            return null;
        }
        return trimmed;
    }

    private static void addMatrixWeight(Map<String, Map<Long, Double>> matrix, String actor, Long tourId, double weight) {
        if (actor == null || tourId == null || !Double.isFinite(weight) || weight <= 0.0) {
            return;
        }
        matrix.computeIfAbsent(actor, k -> new HashMap<>()).merge(tourId, weight, Double::sum);
    }

    private static void promotePrimaryAction(Map<Long, String> map, Long tourId, String candidate) {
        String existing = map.get(tourId);
        if (existing == null || actionPriority(candidate) > actionPriority(existing)) {
            map.put(tourId, candidate);
        }
    }

    private static int actionPriority(String action) {
        if (action == null) {
            return 0;
        }
        return switch (action) {
            case "order", "booking" -> 6;
            case "inquiry", "consult" -> 5;
            case "favorite" -> 4;
            case "compare" -> 3;
            case "click_rec" -> 2;
            default -> 1;
        };
    }

    private static String resolveProfileMode(int interactionCount, boolean hasExplicitPrefs) {
        if (interactionCount >= 3) {
            return "active";
        }
        if (hasExplicitPrefs || interactionCount >= 1) {
            return "light";
        }
        return "cold";
    }

    private static Set<String> collectAllKnownTags(Map<Long, TourFeatureExtractor.TourFeature> tourFeatures,
                                                   Map<Long, TourFeatureExtractor.DestinationFeature> destFeatures) {
        Set<String> tags = new HashSet<>();
        if (tourFeatures != null) {
            for (TourFeatureExtractor.TourFeature tf : tourFeatures.values()) {
                tags.addAll(tf.getTags());
            }
        }
        if (destFeatures != null) {
            for (TourFeatureExtractor.DestinationFeature df : destFeatures.values()) {
                tags.addAll(df.getTags());
            }
        }
        return tags;
    }

    private static String extractSearchKeyword(String metadataJson) {
        if (metadataJson == null || metadataJson.isBlank()) {
            return null;
        }
        try {
            JsonNode node = JSON.readTree(metadataJson);
            for (String key : List.of("keyword", "q", "query", "tag")) {
                JsonNode val = node.get(key);
                if (val != null && val.isTextual() && !val.asText().isBlank()) {
                    return val.asText().trim();
                }
            }
        } catch (Exception ignored) {
            // 忽略非法 JSON 元数据
        }
        return null;
    }

    private static void applySeasonPreference(double[] seasonPref, String season, double weight) {
        if (season == null || season.isBlank()) {
            return;
        }
        String s = season.trim().toLowerCase(Locale.ROOT);
        int[] months = switch (s) {
            case "spring", "春季", "春" -> new int[]{3, 4, 5};
            case "summer", "夏季", "夏" -> new int[]{6, 7, 8};
            case "autumn", "fall", "秋季", "秋" -> new int[]{9, 10, 11};
            case "winter", "冬季", "冬" -> new int[]{12, 1, 2};
            default -> new int[0];
        };
        for (int m : months) {
            seasonPref[m - 1] += weight;
        }
    }

    private static Map<String, Double> normalizeSparseVector(Map<String, Double> raw) {
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyMap();
        }
        double normSq = 0.0;
        for (Double v : raw.values()) {
            if (v != null && Double.isFinite(v)) {
                normSq += v * v;
            }
        }
        if (normSq <= 1e-12) {
            return Collections.emptyMap();
        }
        double norm = Math.sqrt(normSq);
        Map<String, Double> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, Double> entry : raw.entrySet()) {
            Double v = entry.getValue();
            if (v != null && Double.isFinite(v)) {
                normalized.put(entry.getKey(), v / norm);
            }
        }
        return normalized;
    }

    /**
     * 融合多源显隐式信号后的用户画像不可变对象。
     */
    @Getter
    @Builder
    public static class UserProfile {
        private final Long userId;
        private final String visitorId;
        private final String actorKey;
        private final String mode;
        private final int effectiveInteractionCount;
        private final boolean hasExplicitPreferences;
        private final boolean hasSessionFilters;
        private final Map<Long, Double> tourInteractionWeights;
        private final Map<Long, String> tourPrimaryAction;
        private final Map<Long, Double> destinationWeights;
        private final Set<Long> bookedTourIds;
        private final Set<Long> favoritedTourIds;
        private final Map<String, Double> tagVector;
        private final Set<String> explicitTagSet;
        private final List<String> topTags;
        private final Double preferredLogPrice;
        private final String preferredBudgetLevel;
        private final Double preferredDays;
        private final String preferredDaysRange;
        private final double[] preferredSeasonalVector;
    }
}
