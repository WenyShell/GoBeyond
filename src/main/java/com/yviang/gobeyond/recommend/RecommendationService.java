package com.yviang.gobeyond.recommend;

import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.recommend.dto.*;

import java.util.List;

/**
 * 混合推荐领域服务接口（纯领域契约，不依赖 Servlet API）。
 *
 * <p>供 REST 控制器（{@code RecommendationController}）、线路列表/推荐服务（{@code TourServiceImpl}）
 * 以及后续 Spring AI 工具集（{@code AiTravelTools}）直接注入调用。</p>
 */
public interface RecommendationService {

    /**
     * 为指定用户或匿名访客执行个性化混合推荐（三档自适应融合 + MMR 多样性重排 + 可解释理由）。
     *
     * @param userId    登录用户ID（匿名访问时传 {@code null}）
     * @param visitorId 匿名访客标识（可为空）
     * @param query     推荐查询参数（含条数、场景、月份、排除ID及会话偏好筛选等）
     * @return 个性化推荐响应（含策略标识、画像摘要与推荐线路列表）
     */
    PersonalizedRecommendationResponse recommendForUser(Long userId, String visitorId, RecommendQuery query);

    /**
     * 基于内容相似度与协同过滤共现，为指定线路推荐相似线路（自动排除当前 {@code tourId}）。
     *
     * @param tourId    基准线路ID
     * @param userId    登录用户ID（可选）
     * @param visitorId 匿名访客标识（可选）
     * @param limit     返回条数上限（默认 3，最大 12）
     * @return 相似线路推荐列表
     */
    List<RecommendedTourVO> recommendSimilarTours(Long tourId, Long userId, String visitorId, int limit);

    /**
     * 基于目的地内容特征相似度，为指定目的地推荐相似目的地（自动排除当前 {@code destinationId}）。
     *
     * @param destinationId 基准目的地ID
     * @param limit         返回条数上限（默认 3，最大 12）
     * @return 相似目的地推荐列表
     */
    List<RecommendedDestinationVO> recommendSimilarDestinations(Long destinationId, int limit);

    /**
     * 获取指定用户或匿名访客的当前旅行画像摘要。
     *
     * @param userId    登录用户ID（匿名时传 {@code null}）
     * @param visitorId 匿名访客标识（可选）
     * @return 用户画像摘要视图对象
     */
    UserProfileSummaryVO getUserProfileSummary(Long userId, String visitorId);

    /**
     * 记录用户或匿名访客的交互行为日志（白名单校验 + {@code view} 30 分钟去重防刷；仅落库，不失效全局快照）。
     *
     * @param userId    登录用户ID（匿名时传 {@code null}）
     * @param visitorId 匿名访客标识（可选）
     * @param event     行为上报请求
     * @return {@code true} 表示已落库写入，{@code false} 表示因 30 分钟去重或缺少主体标识而跳过
     */
    boolean recordBehavior(Long userId, String visitorId, BehaviorEventRequest event);

    /**
     * 查询登录用户的显式旅行偏好与融合画像摘要。
     *
     * @param userId 登录用户ID
     * @return 偏好配置与画像摘要
     */
    PreferencesResponse getPreferences(Long userId);

    /**
     * 校验并保存登录用户的显式旅行偏好（支持传空对象清空偏好），并登记推荐快照限流刷新请求。
     *
     * @param userId 登录用户ID
     * @param dto    偏好配置 DTO
     * @return 保存后的偏好配置与最新画像摘要
     */
    PreferencesResponse updatePreferences(Long userId, UserTravelPreferencesDTO dto);

    /**
     * 对给定的候选线路子集按当前用户画像进行混合推荐打分排序（用于 {@code GET /api/tours?sort=match}）。
     *
     * @param candidates 经 SQL 多条件筛选后的在售线路列表
     * @param userId     登录用户ID（匿名时为 {@code null}）
     * @param visitorId  匿名访客标识（可选）
     * @param month      可选出行月份（1-12）
     * @return 按混合推荐得分排序后的推荐视图列表（含 {@code reasonText} 与 {@code matchTags}）
     */
    List<RecommendedTourVO> rankCandidateTours(List<Tour> candidates, Long userId, String visitorId, Integer month);

    /**
     * 对给定的候选线路子集按当前用户画像与可选会话偏好参数进行混合推荐打分排序。
     *
     * @param candidates   经 SQL 多条件筛选后的在售线路列表
     * @param userId       登录用户ID（匿名时为 {@code null}）
     * @param visitorId    匿名访客标识（可选）
     * @param sessionQuery 可选会话偏好参数（含标签/预算/天数/风格/月份）
     * @return 按混合推荐得分排序后的推荐视图列表（含 {@code reasonText} 与 {@code matchTags}）
     */
    default List<RecommendedTourVO> rankCandidateTours(List<Tour> candidates, Long userId, String visitorId, RecommendQuery sessionQuery) {
        return rankCandidateTours(candidates, userId, visitorId, sessionQuery != null ? sessionQuery.getMonth() : null);
    }

    /**
     * 登记进程内推荐快照刷新请求：保留上一版可用快照，按最小刷新间隔在下一次读取时合并重建。
     */
    void invalidateCache();
}
