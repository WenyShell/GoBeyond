package com.yviang.gobeyond.service.impl;

import com.yviang.gobeyond.dto.PageResult;
import com.yviang.gobeyond.dto.TourQueryRequest;
import com.yviang.gobeyond.entity.EntityTag;
import com.yviang.gobeyond.entity.Itinerary;
import com.yviang.gobeyond.entity.Tag;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.mapper.TagMapper;
import com.yviang.gobeyond.mapper.TourMapper;
import com.yviang.gobeyond.recommend.RecommendationService;
import com.yviang.gobeyond.recommend.dto.PersonalizedRecommendationResponse;
import com.yviang.gobeyond.recommend.dto.RecommendQuery;
import com.yviang.gobeyond.recommend.dto.RecommendedTourVO;
import com.yviang.gobeyond.service.TourService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 旅游产品核心服务实现类。
 *
 * <p>提供产品详情（自动累加浏览量并装配行程与标签）、多维条件筛选分页、热门/精选/推荐查询能力；
 * 当传入 {@code sort=match} 或调用推荐线路接口时，自动委托 {@link RecommendationService} 执行混合推荐打分，
 * 并在返回线路上动态装配非持久化字段 {@code recommendReason} 与 {@code matchTags}。</p>
 */
@Service
public class TourServiceImpl implements TourService {

    private static final int BATCH_FETCH_SIZE = 100;

    private final TourMapper tourMapper;
    private final TagMapper tagMapper;
    private final RecommendationService recommendationService;

    /**
     * Spring 依赖注入构造器，接入混合推荐引擎。
     *
     * @param tourMapper            旅游产品 Mapper
     * @param tagMapper             标签 Mapper
     * @param recommendationService 混合推荐领域服务（允许为空以兼容轻量单元测试）
     */
    @Autowired
    public TourServiceImpl(TourMapper tourMapper,
                           TagMapper tagMapper,
                           @Autowired(required = false) RecommendationService recommendationService) {
        this.tourMapper = tourMapper;
        this.tagMapper = tagMapper;
        this.recommendationService = recommendationService;
    }

    /**
     * 兼容历史单元测试的双参构造器（未注入推荐引擎时自动降级为数据库基础排序）。
     *
     * @param tourMapper 旅游产品 Mapper
     * @param tagMapper  标签 Mapper
     */
    public TourServiceImpl(TourMapper tourMapper, TagMapper tagMapper) {
        this(tourMapper, tagMapper, null);
    }

    /**
     * 查询单条在售线路详情，同步递增浏览次数并装配行程安排与关联标签。
     *
     * @param id 线路ID
     * @return 线路详情实体，不存在时返回 {@code null}
     */
    @Override
    public Tour getById(Long id) {
        Tour tour = tourMapper.selectById(id);
        if (tour != null) {
            tourMapper.incrementViewCount(id);
            tour.setItineraries(tourMapper.selectTourItinerary(id));
            tour.setTags(tagMapper.selectByTourId(id));
        }
        return tour;
    }

    /**
     * 获取全部上架线路并批量装配关联标签。
     *
     * @return 上架线路列表
     */
    @Override
    public List<Tour> getAllActive() {
        List<Tour> tours = tourMapper.selectAllActive();
        attachTags(tours);
        return tours;
    }

    /**
     * 多维条件分页查询上架线路。
     *
     * <p>支持关键词、目的地、标签、价格区间、天数区间过滤；当 {@code sort=match} 且推荐引擎可用时，
     * 先按 SQL 条件筛出全部匹配候选，再委托混合推荐引擎打分重排、装配推荐理由与命中标签并按页切片，
     * 保证与存量筛选及分页协议 100% 兼容。</p>
     *
     * @param query 查询条件（为空时采用默认分页条件）
     * @return 分页结果对象
     */
    @Override
    public PageResult<Tour> queryTours(TourQueryRequest query) {
        TourQueryRequest effective = (query == null) ? new TourQueryRequest() : query;
        if (effective.getKeyword() != null) {
            String trimmed = effective.getKeyword().trim();
            effective.setKeyword(trimmed.isEmpty() ? null : trimmed);
        }

        long total = tourMapper.countActiveTours(effective);
        if (total <= 0) {
            return PageResult.of(Collections.emptyList(), 0, effective.getSafePage(), effective.getSafeSize());
        }

        if ("match".equalsIgnoreCase(effective.getSort()) && recommendationService != null) {
            return queryToursSortedByMatch(effective, total);
        }

        List<Tour> list = tourMapper.queryActiveTours(effective);
        attachTags(list);
        return PageResult.of(list, total, effective.getSafePage(), effective.getSafeSize());
    }

    /**
     * 查询指定目的地下所有在售线路并装配标签。
     *
     * @param destinationId 目的地ID
     * @return 线路列表
     */
    @Override
    public List<Tour> getByDestinationId(Long destinationId) {
        List<Tour> tours = tourMapper.selectByDestinationId(destinationId);
        attachTags(tours);
        return tours;
    }

    /**
     * 按关键词模糊检索上架线路并装配标签。
     *
     * @param keyword 搜索关键词
     * @return 匹配线路列表
     */
    @Override
    public List<Tour> search(String keyword) {
        List<Tour> tours = tourMapper.search(keyword == null ? "" : keyword.trim());
        attachTags(tours);
        return tours;
    }

    /**
     * 按预订量降序获取热门线路。
     *
     * @param limit 返回条数上限
     * @return 热门线路列表
     */
    @Override
    public List<Tour> getHotTours(int limit) {
        List<Tour> tours = tourMapper.selectHotTours(limit);
        attachTags(tours);
        return tours;
    }

    /**
     * 获取推荐线路（优先委托混合推荐引擎，按当前线程 {@link UserContext} 自动个性化）。
     *
     * @param limit 返回条数上限
     * @return 推荐线路列表
     */
    @Override
    public List<Tour> getRecommendedTours(int limit) {
        return getRecommendedTours(limit, UserContext.getCurrentUserId(), null);
    }

    /**
     * 基于显式传入的用户ID或访客标识获取混合推荐线路，并装配非持久化字段 {@code recommendReason} 与 {@code matchTags}。
     *
     * @param limit     返回条数上限
     * @param userId    登录用户ID（匿名时为 {@code null}）
     * @param visitorId 匿名访客标识（可选）
     * @return 推荐线路列表
     */
    @Override
    public List<Tour> getRecommendedTours(int limit, Long userId, String visitorId) {
        int safeLimit = Math.max(1, Math.min(limit <= 0 ? 4 : limit, 20));
        if (recommendationService != null) {
            RecommendQuery recQuery = new RecommendQuery();
            recQuery.setLimit(safeLimit);
            recQuery.setScene("home");
            PersonalizedRecommendationResponse response = recommendationService.recommendForUser(userId, visitorId, recQuery);
            if (response != null && response.getItems() != null && !response.getItems().isEmpty()) {
                List<Tour> recommended = new ArrayList<>(response.getItems().size());
                for (RecommendedTourVO item : response.getItems()) {
                    if (item != null && item.getTour() != null) {
                        Tour tour = item.getTour();
                        tour.setRecommendReason(item.getReasonText());
                        tour.setMatchTags(item.getMatchTags());
                        recommended.add(tour);
                    }
                }
                if (!recommended.isEmpty()) {
                    return recommended;
                }
            }
        }
        List<Tour> fallback = tourMapper.selectRecommendedTours(safeLimit);
        attachTags(fallback);
        return fallback;
    }

    /**
     * 按人工精选排序与评分获取精选线路。
     *
     * @param limit 返回条数上限
     * @return 精选线路列表
     */
    @Override
    public List<Tour> getFeaturedTours(int limit) {
        List<Tour> tours = tourMapper.selectFeaturedTours(limit);
        attachTags(tours);
        return tours;
    }

    /**
     * 查询指定线路的逐日行程安排列表。
     *
     * @param tourId 线路ID
     * @return 行程列表
     */
    @Override
    public List<Itinerary> getTourItinerary(Long tourId) {
        return tourMapper.selectTourItinerary(tourId);
    }

    /**
     * {@code sort=match} 专属分页路径：先完整拉取当前筛选命中的在售候选，再由推荐引擎重排并切片。
     */
    private PageResult<Tour> queryToursSortedByMatch(TourQueryRequest effective, long total) {
        List<Tour> allMatching = fetchAllMatchingTours(effective, total);
        attachTags(allMatching);

        Long effectiveUserId = effective.getUserId() != null ? effective.getUserId() : UserContext.getCurrentUserId();
        RecommendQuery sessionQuery = new RecommendQuery();
        sessionQuery.setScene("tours");
        if (effective.getTags() != null) {
            sessionQuery.setTags(effective.getTags());
        }
        if (effective.getBudgetLevel() != null) {
            sessionQuery.setBudgetLevel(effective.getBudgetLevel());
        }
        if (effective.getDaysRange() != null) {
            sessionQuery.setDaysRange(effective.getDaysRange());
        }
        if (effective.getTravelStyles() != null) {
            sessionQuery.setTravelStyles(effective.getTravelStyles());
        }
        List<RecommendedTourVO> ranked = recommendationService.rankCandidateTours(
                allMatching, effectiveUserId, effective.getVisitorId(), sessionQuery
        );

        List<Tour> orderedTours = new ArrayList<>(ranked.size());
        for (RecommendedTourVO item : ranked) {
            if (item != null && item.getTour() != null) {
                Tour tour = item.getTour();
                tour.setRecommendReason(item.getReasonText());
                tour.setMatchTags(item.getMatchTags());
                orderedTours.add(tour);
            }
        }

        int safePage = effective.getSafePage();
        int safeSize = effective.getSafeSize();
        int offset = effective.getOffset();
        if (offset >= orderedTours.size()) {
            return PageResult.of(Collections.emptyList(), total, safePage, safeSize);
        }
        int end = Math.min(offset + safeSize, orderedTours.size());
        return PageResult.of(new ArrayList<>(orderedTours.subList(offset, end)), total, safePage, safeSize);
    }

    private List<Tour> fetchAllMatchingTours(TourQueryRequest source, long total) {
        List<Tour> all = new ArrayList<>((int) Math.min(total, 500));
        int totalPages = (int) Math.ceil((double) Math.min(total, 500) / BATCH_FETCH_SIZE);
        for (int p = 1; p <= Math.max(1, totalPages); p++) {
            TourQueryRequest batchQuery = new TourQueryRequest();
            batchQuery.setKeyword(source.getKeyword());
            batchQuery.setDestinationId(source.getDestinationId());
            batchQuery.setTagId(source.getTagId());
            batchQuery.setMinPrice(source.getMinPrice());
            batchQuery.setMaxPrice(source.getMaxPrice());
            batchQuery.setMinDays(source.getMinDays());
            batchQuery.setMaxDays(source.getMaxDays());
            batchQuery.setSort("default");
            batchQuery.setPage(p);
            batchQuery.setSize(BATCH_FETCH_SIZE);
            List<Tour> chunk = tourMapper.queryActiveTours(batchQuery);
            if (chunk == null || chunk.isEmpty()) {
                break;
            }
            all.addAll(chunk);
            if (chunk.size() < BATCH_FETCH_SIZE) {
                break;
            }
        }
        return all;
    }

    /**
     * 批量装配线路关联标签：多条记录时走 {@code TagMapper.selectByTourIds} 消除 N+1 查询。
     */
    private void attachTags(List<Tour> tours) {
        if (tours == null || tours.isEmpty()) {
            return;
        }
        if (tours.size() == 1) {
            Tour single = tours.get(0);
            if (single != null && single.getId() != null) {
                single.setTags(tagMapper.selectByTourId(single.getId()));
            }
            return;
        }

        List<Long> tourIds = new ArrayList<>(tours.size());
        for (Tour tour : tours) {
            if (tour != null && tour.getId() != null) {
                tourIds.add(tour.getId());
            }
        }
        if (tourIds.isEmpty()) {
            return;
        }

        List<EntityTag> batchRows = tagMapper.selectByTourIds(tourIds);
        Map<Long, List<Tag>> grouped = new HashMap<>();
        if (batchRows != null) {
            for (EntityTag row : batchRows) {
                if (row != null && row.getTargetId() != null) {
                    grouped.computeIfAbsent(row.getTargetId(), k -> new ArrayList<>()).add(row.toTag());
                }
            }
        }
        for (Tour tour : tours) {
            if (tour != null && tour.getId() != null) {
                tour.setTags(grouped.getOrDefault(tour.getId(), Collections.emptyList()));
            }
        }
    }
}
