package com.yviang.gobeyond.favorite.impl;

import com.yviang.gobeyond.entity.*;
import com.yviang.gobeyond.exception.BadRequestException;
import com.yviang.gobeyond.exception.NotFoundException;
import com.yviang.gobeyond.exception.UnauthorizedException;
import com.yviang.gobeyond.favorite.FavoriteService;
import com.yviang.gobeyond.favorite.dto.*;
import com.yviang.gobeyond.mapper.*;
import com.yviang.gobeyond.recommend.RecommendationService;
import com.yviang.gobeyond.recommend.engine.ImplicitFeedbackProfiler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 用户收藏服务实现类。
 *
 * <p><b>强归属语义</b>：所有读写方法严格以调用方传入的 {@code userId}（来源于 {@code UserContext}）为归属主体，
 * 杜绝越权访问；写操作在事务内同步落库行为日志并通知 {@link RecommendationService#invalidateCache()}。</p>
 */
@Service
@RequiredArgsConstructor
public class FavoriteServiceImpl implements FavoriteService {

    private static final Set<String> ALLOWED_TARGET_TYPES = Set.of("tour", "destination");
    private static final int MAX_SYNC_BATCH_SIZE = 100;

    private final UserFavoriteMapper userFavoriteMapper;
    private final UserBehaviorLogMapper userBehaviorLogMapper;
    private final TourMapper tourMapper;
    private final DestinationMapper destinationMapper;
    private final TagMapper tagMapper;
    private final RecommendationService recommendationService;

    /**
     * 查询指定用户的收藏列表。
     *
     * <p>强归属校验当前 {@code userId}，可选按 {@code targetType}（{@code tour}/{@code destination}）过滤，
     * 仅装配状态为有效在售/上架的实体并批量回填标签以消除 N+1 查询。</p>
     *
     * @param userId     当前登录用户ID（来源于 {@code UserContext}）
     * @param targetType 可选分类过滤（为 {@code null} 或空串时返回全部分类）
     * @return 收藏列表视图（包含有效实体及对应 ID 集合）
     */
    @Override
    public FavoriteListResponse getFavorites(Long userId, String targetType) {
        requireUserId(userId);
        String normalizedType = normalizeOptionalTargetType(targetType);

        List<UserFavorite> rows = userFavoriteMapper.selectByUserId(userId, normalizedType);
        if (rows == null || rows.isEmpty()) {
            return FavoriteListResponse.builder().build();
        }

        List<Long> tourIds = new ArrayList<>();
        List<Long> destIds = new ArrayList<>();
        for (UserFavorite row : rows) {
            if (row == null || row.getTargetId() == null) {
                continue;
            }
            if ("tour".equalsIgnoreCase(row.getTargetType())) {
                tourIds.add(row.getTargetId());
            } else if ("destination".equalsIgnoreCase(row.getTargetType())) {
                destIds.add(row.getTargetId());
            }
        }

        // 批量装配有效线路实体及标签，消除 selectById 与标签查询的 N+1
        Map<Long, Tour> tourById = tourIds.isEmpty()
                ? Collections.emptyMap()
                : indexById(tourMapper.selectByIds(tourIds), Tour::getId);
        List<Tour> tours = new ArrayList<>();
        List<Long> validTourIds = new ArrayList<>();
        for (Long tid : tourIds) {
            Tour tour = tourById.get(tid);
            if (tour != null && Integer.valueOf(1).equals(tour.getStatus())) {
                tours.add(tour);
                validTourIds.add(tid);
            }
        }
        attachTourTagsBatch(tours);

        // 批量装配有效目的地实体及标签
        Map<Long, Destination> destById = destIds.isEmpty()
                ? Collections.emptyMap()
                : indexById(destinationMapper.selectByIds(destIds), Destination::getId);
        List<Destination> destinations = new ArrayList<>();
        List<Long> validDestIds = new ArrayList<>();
        for (Long did : destIds) {
            Destination dest = destById.get(did);
            if (dest != null && Integer.valueOf(1).equals(dest.getStatus())) {
                destinations.add(dest);
                validDestIds.add(did);
            }
        }
        attachDestTagsBatch(destinations);

        return FavoriteListResponse.builder()
                .tours(tours)
                .destinations(destinations)
                .tourIds(validTourIds)
                .destinationIds(validDestIds)
                .build();
    }

    /**
     * 事务性切换指定目标的收藏状态。
     *
     * <p>在单事务内校验用户与目标存在性：已收藏则删除并记录 {@code unfavorite} 行为日志，
     * 未收藏则通过数据库 {@code INSERT IGNORE} 幂等写入并记录 {@code favorite} 行为日志；
     * 变更后主动触发 {@link RecommendationService#invalidateCache()} 使推荐画像缓存立即失效。</p>
     *
     * @param userId  当前登录用户ID
     * @param request 收藏切换请求（目标类型与目标ID）
     * @return 切换后的最新收藏状态与用户当前收藏总数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FavoriteToggleResponse toggleFavorite(Long userId, FavoriteToggleRequest request) {
        requireUserId(userId);
        if (request == null) {
            throw new BadRequestException("请求体不能为空");
        }
        String targetType = validateTargetType(request.getTargetType());
        Long targetId = validateTargetId(request.getTargetId());
        ensureTargetExists(targetType, targetId);

        UserFavorite existing = userFavoriteMapper.selectByUserAndTarget(userId, targetType, targetId);
        boolean favorited;
        LocalDateTime now = LocalDateTime.now();

        if (existing != null) {
            userFavoriteMapper.deleteByUserAndTarget(userId, targetType, targetId);
            favorited = false;
            recordFavoriteBehavior(userId, targetType, targetId, "unfavorite", BigDecimal.ZERO, now);
        } else {
            UserFavorite favorite = new UserFavorite();
            favorite.setUserId(userId);
            favorite.setTargetType(targetType);
            favorite.setTargetId(targetId);
            favorite.setCreateTime(now);
            userFavoriteMapper.insertIgnore(favorite);
            favorited = true;
            recordFavoriteBehavior(
                    userId, targetType, targetId, "favorite",
                    BigDecimal.valueOf(ImplicitFeedbackProfiler.WEIGHT_FAVORITE), now
            );
        }

        if (recommendationService != null) {
            recommendationService.invalidateCache();
        }
        int totalCount = userFavoriteMapper.countByUserId(userId);
        return FavoriteToggleResponse.builder()
                .favorited(favorited)
                .count(totalCount)
                .build();
    }

    /**
     * 事务性批量幂等同步前端离线收藏项。
     *
     * <p>限制单次批次上限（最多 {@value #MAX_SYNC_BATCH_SIZE} 条），通过请求内内存去重、目标真实存在性校验
     * 与数据库 {@code INSERT IGNORE} 保障重复同步幂等；仅对本次实际新增的记录写入 {@code favorite} 行为日志，
     * 并在存在新增记录时联动调用 {@link RecommendationService#invalidateCache()} 刷新推荐缓存，最终返回最新全量收藏。</p>
     *
     * @param userId  当前登录用户ID
     * @param request 离线收藏同步请求体
     * @return 合并后的最新全量收藏列表
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FavoriteListResponse syncFavorites(Long userId, FavoriteSyncRequest request) {
        requireUserId(userId);
        List<FavoriteSyncItem> items = (request != null && request.getItems() != null)
                ? request.getItems()
                : Collections.emptyList();
        if (items.size() > MAX_SYNC_BATCH_SIZE) {
            throw new BadRequestException("单次最多同步 " + MAX_SYNC_BATCH_SIZE + " 条收藏");
        }

        // 先按类型去重并批量校验目标存在性，避免在循环内逐条 selectById 造成 N+1
        List<FavoriteSyncItem> candidates = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Set<Long> tourIds = new LinkedHashSet<>();
        Set<Long> destIds = new LinkedHashSet<>();
        for (FavoriteSyncItem item : items) {
            if (item == null || item.getTargetType() == null || item.getTargetId() == null || item.getTargetId() <= 0) {
                continue;
            }
            String targetType = item.getTargetType().trim().toLowerCase(Locale.ROOT);
            if (!ALLOWED_TARGET_TYPES.contains(targetType)) {
                continue;
            }
            String dedupKey = targetType + "#" + item.getTargetId();
            if (!seen.add(dedupKey)) {
                continue;
            }
            candidates.add(item);
            if ("tour".equals(targetType)) {
                tourIds.add(item.getTargetId());
            } else {
                destIds.add(item.getTargetId());
            }
        }

        Set<Long> existingTourIds = findExistingTourIds(new ArrayList<>(tourIds));
        Set<Long> existingDestIds = findExistingDestinationIds(new ArrayList<>(destIds));

        boolean anyInserted = false;
        LocalDateTime now = LocalDateTime.now();
        for (FavoriteSyncItem item : candidates) {
            String targetType = item.getTargetType().trim().toLowerCase(Locale.ROOT);
            boolean exists = "tour".equals(targetType)
                    ? existingTourIds.contains(item.getTargetId())
                    : existingDestIds.contains(item.getTargetId());
            // 仅合并真实存在的在售线路或上架目的地，避免离线脏 ID 污染收藏表
            if (!exists) {
                continue;
            }

            UserFavorite fav = new UserFavorite();
            fav.setUserId(userId);
            fav.setTargetType(targetType);
            fav.setTargetId(item.getTargetId());
            fav.setCreateTime(now);
            int inserted = userFavoriteMapper.insertIgnore(fav);
            if (inserted > 0) {
                anyInserted = true;
                recordFavoriteBehavior(
                        userId, targetType, item.getTargetId(), "favorite",
                        BigDecimal.valueOf(ImplicitFeedbackProfiler.WEIGHT_FAVORITE), now
                );
            }
        }

        if (anyInserted && recommendationService != null) {
            recommendationService.invalidateCache();
        }
        return getFavorites(userId, null);
    }

    private void recordFavoriteBehavior(Long userId,
                                        String targetType,
                                        Long targetId,
                                        String actionType,
                                        BigDecimal weight,
                                        LocalDateTime now) {
        UserBehaviorLog log = new UserBehaviorLog();
        log.setUserId(userId);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setActionType(actionType);
        log.setSourceScene("favorites");
        log.setWeight(weight);
        log.setCreateTime(now);
        userBehaviorLogMapper.insert(log);
    }

    private Set<Long> findExistingTourIds(List<Long> ids) {
        if (ids.isEmpty()) {
            return Collections.emptySet();
        }
        List<Tour> rows = tourMapper.selectByIds(ids);
        Set<Long> existing = new HashSet<>();
        if (rows != null) {
            for (Tour tour : rows) {
                if (tour != null && tour.getId() != null
                        && (tour.getIsDeleted() == null || tour.getIsDeleted() == 0)) {
                    existing.add(tour.getId());
                }
            }
        }
        return existing;
    }

    private Set<Long> findExistingDestinationIds(List<Long> ids) {
        if (ids.isEmpty()) {
            return Collections.emptySet();
        }
        List<Destination> rows = destinationMapper.selectByIds(ids);
        Set<Long> existing = new HashSet<>();
        if (rows != null) {
            for (Destination destination : rows) {
                if (destination != null && destination.getId() != null
                        && (destination.getIsDeleted() == null || destination.getIsDeleted() == 0)) {
                    existing.add(destination.getId());
                }
            }
        }
        return existing;
    }

    private <T> Map<Long, T> indexById(List<T> rows, java.util.function.Function<T, Long> idExtractor) {
        Map<Long, T> result = new HashMap<>();
        if (rows != null) {
            for (T row : rows) {
                if (row != null) {
                    Long id = idExtractor.apply(row);
                    if (id != null) {
                        result.put(id, row);
                    }
                }
            }
        }
        return result;
    }

    private void attachTourTagsBatch(List<Tour> tours) {
        if (tours.isEmpty()) {
            return;
        }
        List<Long> ids = tours.stream().map(Tour::getId).toList();
        List<EntityTag> entityTags = tagMapper.selectByTourIds(ids);
        Map<Long, List<Tag>> tagMap = new HashMap<>();
        if (entityTags != null) {
            for (EntityTag et : entityTags) {
                if (et != null && et.getTargetId() != null) {
                    tagMap.computeIfAbsent(et.getTargetId(), k -> new ArrayList<>()).add(et.toTag());
                }
            }
        }
        for (Tour tour : tours) {
            tour.setTags(tagMap.getOrDefault(tour.getId(), Collections.emptyList()));
        }
    }

    private void attachDestTagsBatch(List<Destination> destinations) {
        if (destinations.isEmpty()) {
            return;
        }
        List<Long> ids = destinations.stream().map(Destination::getId).toList();
        List<EntityTag> entityTags = tagMapper.selectByDestinationIds(ids);
        Map<Long, List<Tag>> tagMap = new HashMap<>();
        if (entityTags != null) {
            for (EntityTag et : entityTags) {
                if (et != null && et.getTargetId() != null) {
                    tagMap.computeIfAbsent(et.getTargetId(), k -> new ArrayList<>()).add(et.toTag());
                }
            }
        }
        for (Destination dest : destinations) {
            dest.setTags(tagMap.getOrDefault(dest.getId(), Collections.emptyList()));
        }
    }

    private void requireUserId(Long userId) {
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
    }

    private String normalizeOptionalTargetType(String targetType) {
        if (targetType == null || targetType.isBlank()) {
            return null;
        }
        return validateTargetType(targetType);
    }

    private String validateTargetType(String targetType) {
        if (targetType == null || targetType.isBlank()) {
            throw new BadRequestException("targetType 不能为空，仅支持 tour 或 destination");
        }
        String normalized = targetType.trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_TARGET_TYPES.contains(normalized)) {
            throw new BadRequestException("targetType 不合法，仅支持 tour 或 destination");
        }
        return normalized;
    }

    private Long validateTargetId(Long targetId) {
        if (targetId == null || targetId <= 0) {
            throw new BadRequestException("targetId 必须为正整数");
        }
        return targetId;
    }

    private void ensureTargetExists(String targetType, Long targetId) {
        if (!targetExists(targetType, targetId)) {
            throw new NotFoundException("tour".equals(targetType) ? "旅游线路不存在" : "目的地不存在");
        }
    }

    private boolean targetExists(String targetType, Long targetId) {
        if ("tour".equals(targetType)) {
            Tour tour = tourMapper.selectById(targetId);
            return tour != null && (tour.getIsDeleted() == null || tour.getIsDeleted() == 0);
        }
        Destination dest = destinationMapper.selectById(targetId);
        return dest != null && (dest.getIsDeleted() == null || dest.getIsDeleted() == 0);
    }
}
