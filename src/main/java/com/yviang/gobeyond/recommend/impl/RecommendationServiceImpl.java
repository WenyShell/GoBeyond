package com.yviang.gobeyond.recommend.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.entity.*;
import com.yviang.gobeyond.exception.BadRequestException;
import com.yviang.gobeyond.exception.NotFoundException;
import com.yviang.gobeyond.exception.UnauthorizedException;
import com.yviang.gobeyond.mapper.*;
import com.yviang.gobeyond.recommend.RecommendationService;
import com.yviang.gobeyond.recommend.dto.*;
import com.yviang.gobeyond.recommend.engine.HybridRecommender;
import com.yviang.gobeyond.recommend.engine.ImplicitFeedbackProfiler;
import com.yviang.gobeyond.recommend.engine.ItemCfEngine;
import com.yviang.gobeyond.recommend.engine.TourFeatureExtractor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 混合推荐领域服务实现类。
 *
 * <p><b>缓存与线程安全语义</b>：采用 {@code volatile} 不可变快照（{@link EngineSnapshot}）配合
 * 双重检查锁（DCL）在进程内缓存特征向量、热度/精选分及 Item-CF 相似度矩阵，默认 TTL 5 分钟；
 * 高频行为上报仅落库、不触发全局快照失效；偏好/收藏等显式失效仅登记脏标记，
 * 按最小刷新间隔合并突发重建，并始终保留上一版可用快照（重建失败时降级继续服务旧快照）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecommendationServiceImpl implements RecommendationService {

    /** 进程内快照缓存 TTL：5 分钟 */
    static final long SNAPSHOT_TTL_MILLIS = 5 * 60 * 1000L;

    /** 显式失效刷新与失败重试之间的最小间隔：合并突发失效并限制重试开销 */
    static final long SNAPSHOT_REFRESH_COOLDOWN_MILLIS = 30 * 1000L;

    /** {@code view} 行为防刷去重时间窗口：30 分钟 */
    private static final long VIEW_DEDUP_MINUTES = 30L;

    /** 加载用于协同过滤与画像的行为日志回溯天数 */
    private static final long BEHAVIOR_LOOKBACK_DAYS = 180L;

    private static final Set<String> ALLOWED_EVENT_ACTIONS = Set.of("view", "click_rec", "compare", "search");
    private static final Set<String> ALLOWED_TARGET_TYPES = Set.of("tour", "destination", "search");
    private static final Set<String> ALLOWED_BUDGET_LEVELS = Set.of("all", "budget", "comfort", "luxury");
    private static final Set<String> ALLOWED_DAYS_RANGES = Set.of("all", "short", "medium", "long");
    private static final Set<String> ALLOWED_SEASONS = Set.of(
            "spring", "summer", "autumn", "fall", "winter",
            "春季", "夏季", "秋季", "冬季", "春", "夏", "秋", "冬"
    );
    private static final int MAX_PREFERENCE_TAGS = 3;
    private static final int MAX_TRAVEL_STYLES = 3;
    private static final int MAX_SEASONS = 4;

    private static final ObjectMapper JSON = new ObjectMapper();

    private final TourMapper tourMapper;
    private final DestinationMapper destinationMapper;
    private final TagMapper tagMapper;
    private final OrderMapper orderMapper;
    private final InquiryMapper inquiryMapper;
    private final UserMapper userMapper;
    private final UserBehaviorLogMapper userBehaviorLogMapper;
    private final UserFavoriteMapper userFavoriteMapper;

    private final TourFeatureExtractor featureExtractor;
    private final ImplicitFeedbackProfiler feedbackProfiler;
    private final ItemCfEngine itemCfEngine;
    private final HybridRecommender hybridRecommender;

    /** 不可变推荐引擎快照（volatile 保证多线程可见性；首次成功加载后永不置空） */
    private volatile EngineSnapshot cachedSnapshot;
    /** 显式失效登记的脏标记，由下一次读取在冷却窗口到期时合并消费 */
    private volatile boolean snapshotRefreshRequested;
    /** 上一次由显式失效触发重建的时间戳，用于合并突发失效 */
    private volatile long lastInvalidationRefreshMillis;
    /** 上一次重建失败的时间戳，用于失败重试退避 */
    private volatile long lastFailedRefreshMillis;
    private final Object snapshotLock = new Object();

    @Override
    public PersonalizedRecommendationResponse recommendForUser(Long userId, String visitorId, RecommendQuery query) {
        RecommendQuery effectiveQuery = query == null ? new RecommendQuery() : query;
        EngineSnapshot snapshot = getOrLoadSnapshot();
        UserTravelPreferencesDTO explicitPrefs = loadUserPreferences(userId);

        ImplicitFeedbackProfiler.UserProfile profile = feedbackProfiler.buildUserProfile(
                userId,
                visitorId,
                explicitPrefs,
                effectiveQuery,
                snapshot.validOrders,
                snapshot.userInquiries,
                snapshot.allFavorites,
                snapshot.recentBehaviors,
                snapshot.tourFeatures,
                snapshot.destFeatures,
                LocalDateTime.now()
        );

        return hybridRecommender.recommendPersonalized(
                snapshot.activeTours,
                snapshot.tourFeatures,
                snapshot.popularityScores,
                snapshot.featuredScores,
                snapshot.cfModel,
                profile,
                effectiveQuery
        );
    }

    @Override
    public List<RecommendedTourVO> recommendSimilarTours(Long tourId, Long userId, String visitorId, int limit) {
        if (tourId == null || tourId <= 0) {
            throw new BadRequestException("线路ID不合法");
        }
        int safeLimit = Math.max(1, Math.min(limit <= 0 ? 3 : limit, 12));
        EngineSnapshot snapshot = getOrLoadSnapshot();
        if (!snapshot.tourFeatures.containsKey(tourId)) {
            Tour dbTour = tourMapper.selectById(tourId);
            if (dbTour == null) {
                throw new NotFoundException("旅游线路不存在");
            }
            return Collections.emptyList();
        }
        return hybridRecommender.recommendSimilarTours(
                tourId,
                snapshot.activeTours,
                snapshot.tourFeatures,
                snapshot.cfModel,
                LocalDate.now().getMonthValue(),
                safeLimit
        );
    }

    @Override
    public List<RecommendedDestinationVO> recommendSimilarDestinations(Long destinationId, int limit) {
        if (destinationId == null || destinationId <= 0) {
            throw new BadRequestException("目的地ID不合法");
        }
        int safeLimit = Math.max(1, Math.min(limit <= 0 ? 3 : limit, 12));
        EngineSnapshot snapshot = getOrLoadSnapshot();
        if (!snapshot.destFeatures.containsKey(destinationId)) {
            Destination dbDest = destinationMapper.selectById(destinationId);
            if (dbDest == null) {
                throw new NotFoundException("目的地不存在");
            }
            return Collections.emptyList();
        }
        return hybridRecommender.recommendSimilarDestinations(
                destinationId,
                snapshot.activeDestinations,
                snapshot.destFeatures,
                safeLimit
        );
    }

    @Override
    public UserProfileSummaryVO getUserProfileSummary(Long userId, String visitorId) {
        EngineSnapshot snapshot = getOrLoadSnapshot();
        UserTravelPreferencesDTO explicitPrefs = loadUserPreferences(userId);
        ImplicitFeedbackProfiler.UserProfile profile = feedbackProfiler.buildUserProfile(
                userId,
                visitorId,
                explicitPrefs,
                null,
                snapshot.validOrders,
                snapshot.userInquiries,
                snapshot.allFavorites,
                snapshot.recentBehaviors,
                snapshot.tourFeatures,
                snapshot.destFeatures,
                LocalDateTime.now()
        );
        return feedbackProfiler.toProfileSummary(profile);
    }

    @Override
    public boolean recordBehavior(Long userId, String visitorId, BehaviorEventRequest event) {
        if (event == null) {
            throw new BadRequestException("行为上报内容不能为空");
        }
        String actionType = normalizeLower(event.getActionType());
        if (actionType == null || !ALLOWED_EVENT_ACTIONS.contains(actionType)) {
            throw new BadRequestException("不支持的行为类型，仅支持 view/click_rec/compare/search");
        }
        String targetType = normalizeLower(event.getTargetType());
        if (targetType == null || !ALLOWED_TARGET_TYPES.contains(targetType)) {
            throw new BadRequestException("不支持的目标类型，仅支持 tour/destination/search");
        }

        Long targetId;
        if ("search".equals(targetType)) {
            targetId = (event.getTargetId() != null && event.getTargetId() > 0) ? event.getTargetId() : 0L;
        } else {
            if (event.getTargetId() == null || event.getTargetId() <= 0) {
                throw new BadRequestException("targetId 必须为正整数");
            }
            targetId = event.getTargetId();
        }

        String normalizedVisitorId = normalizeVisitorId(visitorId);
        // 既未登录也未携带访客标识时静默跳过，避免写入无主脏数据
        if (userId == null && normalizedVisitorId == null) {
            return false;
        }

        LocalDateTime now = LocalDateTime.now();
        // view 行为执行 30 分钟防刷去重
        if ("view".equals(actionType)) {
            int recentCount = userBehaviorLogMapper.countRecentBehavior(
                    userId,
                    userId == null ? normalizedVisitorId : null,
                    targetType,
                    targetId,
                    actionType,
                    now.minusMinutes(VIEW_DEDUP_MINUTES)
            );
            if (recentCount > 0) {
                return false;
            }
        }

        String sourceScene = normalizeScene(event.getSourceScene());
        String metadataJson = serializeMetadata(event.getMetadata());

        UserBehaviorLog record = new UserBehaviorLog();
        record.setUserId(userId);
        record.setVisitorId(userId == null ? normalizedVisitorId : null);
        record.setTargetType(targetType);
        record.setTargetId(targetId);
        record.setActionType(actionType);
        record.setSourceScene(sourceScene);
        record.setWeight(BigDecimal.valueOf(ImplicitFeedbackProfiler.baseWeightForAction(actionType)));
        record.setMetadata(metadataJson);
        record.setCreateTime(now);

        // 高频行为上报只落库，不触发全量特征/TF-IDF/Item-CF 快照重建；
        // 新行为将在 TTL 到期或显式失效（偏好/收藏变更）后的下一次合并刷新中进入快照。
        userBehaviorLogMapper.insert(record);
        return true;
    }

    @Override
    public PreferencesResponse getPreferences(Long userId) {
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new NotFoundException("用户不存在");
        }
        UserTravelPreferencesDTO prefs = parsePreferencesJson(user.getPreferences());
        UserProfileSummaryVO summary = getUserProfileSummary(userId, null);
        return PreferencesResponse.builder()
                .preferences(prefs)
                .profileSummary(summary)
                .build();
    }

    @Override
    public PreferencesResponse updatePreferences(Long userId, UserTravelPreferencesDTO dto) {
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new NotFoundException("用户不存在");
        }

        UserTravelPreferencesDTO normalized = validateAndNormalizePreferences(dto);
        if (normalized.isEffectivelyEmpty()) {
            // 允许传空值清空偏好
            userMapper.updatePreferences(userId, null);
        } else {
            normalized.setUpdatedAt(LocalDateTime.now().toString());
            try {
                String json = JSON.writeValueAsString(normalized);
                userMapper.updatePreferences(userId, json);
            } catch (Exception ex) {
                throw new BadRequestException("偏好设置序列化失败");
            }
        }

        invalidateCache();
        UserProfileSummaryVO summary = getUserProfileSummary(userId, null);
        return PreferencesResponse.builder()
                .preferences(normalized)
                .profileSummary(summary)
                .build();
    }

    @Override
    public List<RecommendedTourVO> rankCandidateTours(List<Tour> candidates, Long userId, String visitorId, Integer month) {
        RecommendQuery query = new RecommendQuery();
        query.setMonth(month);
        return rankCandidateTours(candidates, userId, visitorId, query);
    }

    @Override
    public List<RecommendedTourVO> rankCandidateTours(List<Tour> candidates, Long userId, String visitorId, RecommendQuery sessionQuery) {
        if (candidates == null || candidates.isEmpty()) {
            return Collections.emptyList();
        }
        EngineSnapshot snapshot = getOrLoadSnapshot();
        UserTravelPreferencesDTO explicitPrefs = loadUserPreferences(userId);

        UnboundedLimitRecommendQuery query = new UnboundedLimitRecommendQuery(
                candidates.size(), sessionQuery != null ? sessionQuery.getMonth() : null
        );
        if (sessionQuery != null) {
            if (sessionQuery.getTags() != null) {
                query.setTags(sessionQuery.getTags());
            }
            if (sessionQuery.getBudgetLevel() != null) {
                query.setBudgetLevel(sessionQuery.getBudgetLevel());
            }
            if (sessionQuery.getDaysRange() != null) {
                query.setDaysRange(sessionQuery.getDaysRange());
            }
            if (sessionQuery.getTravelStyles() != null) {
                query.setTravelStyles(sessionQuery.getTravelStyles());
            }
        }

        ImplicitFeedbackProfiler.UserProfile profile = feedbackProfiler.buildUserProfile(
                userId,
                visitorId,
                explicitPrefs,
                query,
                snapshot.validOrders,
                snapshot.userInquiries,
                snapshot.allFavorites,
                snapshot.recentBehaviors,
                snapshot.tourFeatures,
                snapshot.destFeatures,
                LocalDateTime.now()
        );

        // 限制只对当前多维筛选命中的候选子集进行打分排序（limit 放大至 candidates.size()）
        PersonalizedRecommendationResponse response = hybridRecommender.recommendPersonalized(
                candidates,
                snapshot.tourFeatures,
                snapshot.popularityScores,
                snapshot.featuredScores,
                snapshot.cfModel,
                profile,
                query
        );
        return response.getItems();
    }

    @Override
    public void invalidateCache() {
        // 仅登记刷新意图，绝不置空 cachedSnapshot：突发失效在下一次读取时合并为一次重建，
        // 且重建异常时仍可继续服务上一版可用快照。
        this.snapshotRefreshRequested = true;
    }

    /**
     * 获取有效进程内快照；未加载、超过 5 分钟 TTL 或存在已到期显式失效请求时，
     * 在单飞锁内按冷却窗口重建不可变快照，否则直接返回当前可用快照。
     */
    EngineSnapshot getOrLoadSnapshot() {
        EngineSnapshot current = this.cachedSnapshot;
        if (current != null && !needsRefresh(current, System.currentTimeMillis())) {
            return current;
        }
        synchronized (snapshotLock) {
            long now = System.currentTimeMillis();
            current = this.cachedSnapshot;
            if (current != null && !needsRefresh(current, now)) {
                return current;
            }
            boolean byInvalidation = current != null && this.snapshotRefreshRequested;
            return rebuildSnapshot(current, now, byInvalidation);
        }
    }

    private boolean needsRefresh(EngineSnapshot current, long now) {
        if (current == null) {
            return true;
        }
        // 重建失败后的冷却退避优先于 TTL，避免依赖抖动时形成重试风暴
        if ((now - this.lastFailedRefreshMillis) < SNAPSHOT_REFRESH_COOLDOWN_MILLIS) {
            return false;
        }
        if ((now - current.loadedAtMillis) >= SNAPSHOT_TTL_MILLIS) {
            return true;
        }
        return this.snapshotRefreshRequested
                && (now - this.lastInvalidationRefreshMillis) >= SNAPSHOT_REFRESH_COOLDOWN_MILLIS;
    }

    private EngineSnapshot rebuildSnapshot(EngineSnapshot previous, long now, boolean byInvalidation) {
        if (byInvalidation) {
            this.lastInvalidationRefreshMillis = now;
        }
        this.snapshotRefreshRequested = false;
        try {
            EngineSnapshot rebuilt = buildSnapshot(now);
            this.cachedSnapshot = rebuilt;
            return rebuilt;
        } catch (RuntimeException ex) {
            if (previous == null) {
                throw ex;
            }
            // 保留上一版可用快照，待冷却窗口结束后再重试，避免单次依赖抖动导致推荐整体不可用
            this.lastFailedRefreshMillis = now;
            this.snapshotRefreshRequested = true;
            log.warn("Failed to refresh recommendation engine snapshot; keeping last usable snapshot", ex);
            return previous;
        }
    }

    /**
     * 在全量有效上架目录上重建不可变引擎快照（特征空间、TF-IDF、贝叶斯全局均值、热度/精选先验与 Item-CF 模型）。
     *
     * <p><b>防漂移不变式</b>：所有特征与先验均严格基于全量有效上架目录（{@code status = 1 && isDeleted = 0}）
     * 一次性构建，与单次请求的 {@code excludeIds} 或分页/筛选子集完全解耦，彻底杜绝“换一组”引发特征空间漂移。</p>
     */
    private EngineSnapshot buildSnapshot(long loadedAtMillis) {
        List<Tour> activeTours = safeList(tourMapper.selectAllActive()).stream()
                .filter(t -> t != null && t.getId() != null
                        && Integer.valueOf(1).equals(t.getStatus())
                        && (t.getIsDeleted() == null || t.getIsDeleted() == 0))
                .toList();
        List<Destination> activeDestinations = safeList(destinationMapper.selectAllActive()).stream()
                .filter(d -> d != null && d.getId() != null
                        && Integer.valueOf(1).equals(d.getStatus())
                        && (d.getIsDeleted() == null || d.getIsDeleted() == 0))
                .toList();

        Map<Long, Destination> destById = new LinkedHashMap<>();
        List<Long> destIds = new ArrayList<>();
        for (Destination d : activeDestinations) {
            if (d != null && d.getId() != null) {
                destById.put(d.getId(), d);
                destIds.add(d.getId());
            }
        }

        List<Long> tourIds = new ArrayList<>();
        Map<Long, List<Tour>> toursByDest = new HashMap<>();
        for (Tour t : activeTours) {
            if (t != null && t.getId() != null) {
                tourIds.add(t.getId());
                if (t.getDestinationId() != null) {
                    toursByDest.computeIfAbsent(t.getDestinationId(), k -> new ArrayList<>()).add(t);
                    Destination d = destById.get(t.getDestinationId());
                    if (d != null && (t.getDestinationName() == null || t.getDestinationName().isBlank())) {
                        t.setDestinationName(d.getName());
                    }
                }
            }
        }

        // 批量加载线路与目的地标签，彻底消除 N+1 查询
        Map<Long, List<Tag>> tourTagsMap = loadTourTagsBatch(tourIds);
        Map<Long, List<Tag>> destTagsMap = loadDestTagsBatch(destIds);

        for (Tour t : activeTours) {
            if (t != null && t.getId() != null) {
                List<Tag> tags = tourTagsMap.getOrDefault(t.getId(), Collections.emptyList());
                t.setTags(tags);
            }
        }
        for (Destination d : activeDestinations) {
            if (d != null && d.getId() != null) {
                List<Tag> tags = destTagsMap.getOrDefault(d.getId(), Collections.emptyList());
                d.setTags(tags);
            }
        }

        Map<Long, TourFeatureExtractor.TourFeature> tourFeatures = featureExtractor.extractTourFeatures(
                activeTours, destById, tourTagsMap, destTagsMap
        );
        Map<Long, TourFeatureExtractor.DestinationFeature> destFeatures = featureExtractor.extractDestinationFeatures(
                activeDestinations, destTagsMap, toursByDest, tourTagsMap
        );
        Map<Long, Double> popularityScores = featureExtractor.computePopularityScores(activeTours, tourFeatures);
        Map<Long, Double> featuredScores = featureExtractor.computeFeaturedScores(activeTours, tourFeatures);

        List<Order> validOrders = safeList(orderMapper.selectValidOrdersForRecommendation());
        List<Inquiry> userInquiries = safeList(inquiryMapper.selectUserInquiriesForRecommendation());
        List<UserFavorite> allFavorites = safeList(userFavoriteMapper.selectAllForRecommendation());
        List<UserBehaviorLog> recentBehaviors = safeList(
                userBehaviorLogMapper.selectRecentForRecommendation(LocalDateTime.now().minusDays(BEHAVIOR_LOOKBACK_DAYS))
        );

        Map<String, Map<Long, Double>> interactionMatrix = feedbackProfiler.buildGlobalTourInteractionMatrix(
                validOrders, userInquiries, allFavorites, recentBehaviors, LocalDateTime.now()
        );
        ItemCfEngine.ItemCfModel cfModel = itemCfEngine.buildModel(interactionMatrix);

        return new EngineSnapshot(
                loadedAtMillis,
                Collections.unmodifiableList(activeTours),
                Collections.unmodifiableList(activeDestinations),
                tourFeatures,
                destFeatures,
                popularityScores,
                featuredScores,
                cfModel,
                Collections.unmodifiableList(validOrders),
                Collections.unmodifiableList(userInquiries),
                Collections.unmodifiableList(allFavorites),
                Collections.unmodifiableList(recentBehaviors)
        );
    }

    private Map<Long, List<Tag>> loadTourTagsBatch(List<Long> tourIds) {
        if (tourIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<EntityTag> rows = safeList(tagMapper.selectByTourIds(tourIds));
        Map<Long, List<Tag>> grouped = new HashMap<>();
        for (EntityTag row : rows) {
            if (row != null && row.getTargetId() != null) {
                grouped.computeIfAbsent(row.getTargetId(), k -> new ArrayList<>()).add(row.toTag());
            }
        }
        return grouped;
    }

    private Map<Long, List<Tag>> loadDestTagsBatch(List<Long> destIds) {
        if (destIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<EntityTag> rows = safeList(tagMapper.selectByDestinationIds(destIds));
        Map<Long, List<Tag>> grouped = new HashMap<>();
        for (EntityTag row : rows) {
            if (row != null && row.getTargetId() != null) {
                grouped.computeIfAbsent(row.getTargetId(), k -> new ArrayList<>()).add(row.toTag());
            }
        }
        return grouped;
    }

    private UserTravelPreferencesDTO loadUserPreferences(Long userId) {
        if (userId == null) {
            return null;
        }
        User user = userMapper.selectById(userId);
        if (user == null || user.getPreferences() == null || user.getPreferences().isBlank()) {
            return null;
        }
        return parsePreferencesJson(user.getPreferences());
    }

    private UserTravelPreferencesDTO parsePreferencesJson(String rawJson) {
        UserTravelPreferencesDTO empty = new UserTravelPreferencesDTO();
        if (rawJson == null || rawJson.isBlank()) {
            return empty;
        }
        try {
            UserTravelPreferencesDTO parsed = JSON.readValue(rawJson, UserTravelPreferencesDTO.class);
            if (parsed == null) {
                return empty;
            }
            if (parsed.getPreferredTags() == null) {
                parsed.setPreferredTags(new ArrayList<>());
            }
            if (parsed.getTravelStyles() == null) {
                parsed.setTravelStyles(new ArrayList<>());
            }
            if (parsed.getPreferredSeasons() == null) {
                parsed.setPreferredSeasons(new ArrayList<>());
            }
            if (parsed.getBudgetLevel() == null || parsed.getBudgetLevel().isBlank()) {
                parsed.setBudgetLevel("all");
            }
            if (parsed.getDaysRange() == null || parsed.getDaysRange().isBlank()) {
                parsed.setDaysRange("all");
            }
            return parsed;
        } catch (Exception ex) {
            log.warn("Failed to parse user preferences JSON, falling back to empty defaults: {}", ex.getMessage());
            return empty;
        }
    }

    private UserTravelPreferencesDTO validateAndNormalizePreferences(UserTravelPreferencesDTO dto) {
        UserTravelPreferencesDTO normalized = new UserTravelPreferencesDTO();
        if (dto == null) {
            return normalized;
        }

        List<String> tags = cleanDistinctList(dto.getPreferredTags());
        if (tags.size() > MAX_PREFERENCE_TAGS) {
            throw new BadRequestException("偏爱标签最多选择 " + MAX_PREFERENCE_TAGS + " 个");
        }
        normalized.setPreferredTags(tags);

        List<String> styles = cleanDistinctList(dto.getTravelStyles());
        if (styles.size() > MAX_TRAVEL_STYLES) {
            throw new BadRequestException("出行风格最多选择 " + MAX_TRAVEL_STYLES + " 个");
        }
        normalized.setTravelStyles(styles);

        String budget = normalizeLower(dto.getBudgetLevel());
        if (budget == null) {
            budget = "all";
        } else if (!ALLOWED_BUDGET_LEVELS.contains(budget)) {
            throw new BadRequestException("预算档位不合法，仅支持 all/budget/comfort/luxury");
        }
        normalized.setBudgetLevel(budget);

        String days = normalizeLower(dto.getDaysRange());
        if (days == null) {
            days = "all";
        } else if (!ALLOWED_DAYS_RANGES.contains(days)) {
            throw new BadRequestException("行程天数偏好不合法，仅支持 all/short/medium/long");
        }
        normalized.setDaysRange(days);

        List<String> seasons = cleanDistinctList(dto.getPreferredSeasons());
        if (seasons.size() > MAX_SEASONS) {
            throw new BadRequestException("偏好季节最多选择 " + MAX_SEASONS + " 项");
        }
        for (String s : seasons) {
            if (!ALLOWED_SEASONS.contains(s.toLowerCase(Locale.ROOT))) {
                throw new BadRequestException("偏好季节包含非法值：" + s);
            }
        }
        normalized.setPreferredSeasons(seasons);

        return normalized;
    }

    private List<String> cleanDistinctList(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return new ArrayList<>();
        }
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String item : raw) {
            if (item != null) {
                String trimmed = item.trim();
                if (!trimmed.isEmpty()) {
                    if (trimmed.length() > 30) {
                        throw new BadRequestException("偏好标签或风格单条长度不能超过 30 个字符");
                    }
                    set.add(trimmed);
                }
            }
        }
        return new ArrayList<>(set);
    }

    private String serializeMetadata(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return null;
        }
        try {
            String json = JSON.writeValueAsString(metadata);
            if (json.length() > 2000) {
                throw new BadRequestException("metadata 内容过长");
            }
            return json;
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BadRequestException("metadata 格式不合法");
        }
    }

    private String normalizeLower(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String normalizeVisitorId(String visitorId) {
        if (visitorId == null) {
            return null;
        }
        String trimmed = visitorId.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
    }

    private String normalizeScene(String scene) {
        if (scene == null) {
            return null;
        }
        String trimmed = scene.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > 32 ? trimmed.substring(0, 32) : trimmed;
    }

    private <T> List<T> safeList(List<T> list) {
        return list == null ? Collections.emptyList() : list;
    }

    /**
     * 专用于线路列表 {@code sort=match} 场景的查询子类，放宽 {@code getSafeLimit()} 至全部候选条数以支持完整分页。
     */
    private static final class UnboundedLimitRecommendQuery extends RecommendQuery {
        private final int candidateCount;

        UnboundedLimitRecommendQuery(int candidateCount, Integer month) {
            this.candidateCount = Math.max(1, candidateCount);
            setScene("tours");
            setMonth(month);
            setExcludeBooked(Boolean.FALSE);
        }

        @Override
        public int getSafeLimit() {
            return candidateCount;
        }
    }

    /**
     * 进程内推荐引擎不可变快照容器。
     */
    static final class EngineSnapshot {
        final long loadedAtMillis;
        final List<Tour> activeTours;
        final List<Destination> activeDestinations;
        final Map<Long, TourFeatureExtractor.TourFeature> tourFeatures;
        final Map<Long, TourFeatureExtractor.DestinationFeature> destFeatures;
        final Map<Long, Double> popularityScores;
        final Map<Long, Double> featuredScores;
        final ItemCfEngine.ItemCfModel cfModel;
        final List<Order> validOrders;
        final List<Inquiry> userInquiries;
        final List<UserFavorite> allFavorites;
        final List<UserBehaviorLog> recentBehaviors;

        EngineSnapshot(long loadedAtMillis,
                       List<Tour> activeTours,
                       List<Destination> activeDestinations,
                       Map<Long, TourFeatureExtractor.TourFeature> tourFeatures,
                       Map<Long, TourFeatureExtractor.DestinationFeature> destFeatures,
                       Map<Long, Double> popularityScores,
                       Map<Long, Double> featuredScores,
                       ItemCfEngine.ItemCfModel cfModel,
                       List<Order> validOrders,
                       List<Inquiry> userInquiries,
                       List<UserFavorite> allFavorites,
                       List<UserBehaviorLog> recentBehaviors) {
            this.loadedAtMillis = loadedAtMillis;
            this.activeTours = activeTours;
            this.activeDestinations = activeDestinations;
            this.tourFeatures = tourFeatures;
            this.destFeatures = destFeatures;
            this.popularityScores = popularityScores;
            this.featuredScores = featuredScores;
            this.cfModel = cfModel;
            this.validOrders = validOrders;
            this.userInquiries = userInquiries;
            this.allFavorites = allFavorites;
            this.recentBehaviors = recentBehaviors;
        }
    }
}
