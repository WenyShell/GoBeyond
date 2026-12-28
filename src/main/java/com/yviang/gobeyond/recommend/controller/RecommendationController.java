package com.yviang.gobeyond.recommend.controller;

import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.recommend.RecommendationService;
import com.yviang.gobeyond.recommend.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 混合推荐系统 REST 控制器。
 *
 * <p><b>鉴权语义</b>（由 {@code AuthInterceptor} 强制保障）：</p>
 * <ul>
 *   <li>可选鉴权（允许匿名或携带有效 Bearer Token 自动绑定画像）：
 *       {@code GET /api/recommendations/personalized}、
 *       {@code GET /api/recommendations/similar/{tourId}}、
 *       {@code GET /api/recommendations/similar-destinations/{destinationId}}、
 *       {@code POST /api/recommendations/events}；</li>
 *   <li>严格鉴权（必须登录，强归属 {@code UserContext.getCurrentUserId()}）：
 *       {@code GET/PUT /api/recommendations/preferences}。</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/recommendations")
@RequiredArgsConstructor
@CrossOrigin
public class RecommendationController {

    private final RecommendationService recommendationService;

    /**
     * 获取个性化线路推荐（三档自适应混合推荐 + 当季冷启动兜底 + 换一组排除）。
     *
     * @param limit         返回条数（默认 6，最大 20）
     * @param scene         来源场景：{@code home} / {@code tours} / {@code ai}
     * @param month         可选目标月份（1-12）
     * @param excludeIds    逗号分隔的排除线路ID（用于前端“换一组”）
     * @param tags          逗号分隔的会话偏好标签
     * @param budgetLevel   预算档位：{@code all} / {@code budget} / {@code comfort} / {@code luxury}
     * @param daysRange     天数档位：{@code all} / {@code short} / {@code medium} / {@code long}
     * @param travelStyles  逗号分隔的出行玩法风格
     * @param excludeBooked 是否直接排除已支付/已完成线路（默认 {@code false}）
     * @param visitorId     请求头 {@code X-Visitor-Id}（匿名访客会话标识）
     * @return 包装后的个性化推荐响应
     */
    @GetMapping("/personalized")
    public Result<PersonalizedRecommendationResponse> personalized(
            @RequestParam(defaultValue = "6") Integer limit,
            @RequestParam(defaultValue = "home") String scene,
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) String excludeIds,
            @RequestParam(required = false) String tags,
            @RequestParam(required = false, defaultValue = "all") String budgetLevel,
            @RequestParam(required = false, defaultValue = "all") String daysRange,
            @RequestParam(required = false) String travelStyles,
            @RequestParam(required = false, defaultValue = "false") Boolean excludeBooked,
            @RequestHeader(value = "X-Visitor-Id", required = false) String visitorId
    ) {
        RecommendQuery query = new RecommendQuery();
        query.setLimit(limit);
        query.setScene(scene);
        query.setMonth(month);
        query.setExcludeIds(parseLongSet(excludeIds));
        query.setTags(parseStringList(tags));
        query.setBudgetLevel(budgetLevel);
        query.setDaysRange(daysRange);
        query.setTravelStyles(parseStringList(travelStyles));
        query.setExcludeBooked(excludeBooked);

        Long userId = UserContext.getCurrentUserId();
        return Result.success(recommendationService.recommendForUser(userId, visitorId, query));
    }

    /**
     * 获取与指定线路相似的推荐线路（自动排除当前 {@code tourId}）。
     *
     * @param tourId    基准线路ID
     * @param limit     返回条数（默认 3，最大 12）
     * @param visitorId 匿名访客标识
     * @return 相似线路推荐列表
     */
    @GetMapping("/similar/{tourId}")
    public Result<List<RecommendedTourVO>> similarTours(
            @PathVariable Long tourId,
            @RequestParam(defaultValue = "3") int limit,
            @RequestHeader(value = "X-Visitor-Id", required = false) String visitorId
    ) {
        Long userId = UserContext.getCurrentUserId();
        return Result.success(recommendationService.recommendSimilarTours(tourId, userId, visitorId, limit));
    }

    /**
     * 获取与指定目的地相似的推荐目的地（自动排除当前 {@code destinationId}）。
     *
     * @param destinationId 基准目的地ID
     * @param limit         返回条数（默认 3，最大 12）
     * @return 相似目的地推荐列表
     */
    @GetMapping("/similar-destinations/{destinationId}")
    public Result<List<RecommendedDestinationVO>> similarDestinations(
            @PathVariable Long destinationId,
            @RequestParam(defaultValue = "3") int limit
    ) {
        return Result.success(recommendationService.recommendSimilarDestinations(destinationId, limit));
    }

    /**
     * 上报用户/访客交互行为事件（{@code view/click_rec/compare/search}）。
     *
     * <p>严禁信任请求体中的用户标识，登录态仅从 {@code UserContext} 解析，匿名态读取 {@code X-Visitor-Id}。</p>
     *
     * @param request   行为事件请求体
     * @param visitorId 匿名访客标识
     * @return 上报回执（含 {@code recorded} 与 {@code deduplicated}）
     */
    @PostMapping("/events")
    public Result<Map<String, Object>> recordEvent(
            @RequestBody(required = false) BehaviorEventRequest request,
            @RequestHeader(value = "X-Visitor-Id", required = false) String visitorId
    ) {
        Long userId = UserContext.getCurrentUserId();
        boolean recorded = recommendationService.recordBehavior(userId, visitorId, request);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("recorded", recorded);
        resp.put("deduplicated", !recorded && request != null && "view".equalsIgnoreCase(request.getActionType()));
        return Result.success(resp);
    }

    /**
     * 查询当前登录用户的显式旅行偏好与画像摘要（严格鉴权）。
     *
     * @return 偏好配置与画像摘要
     */
    @GetMapping("/preferences")
    public Result<PreferencesResponse> getPreferences() {
        return Result.success(recommendationService.getPreferences(UserContext.getCurrentUserId()));
    }

    /**
     * 更新当前登录用户的显式旅行偏好（支持传空对象清空偏好，严格鉴权）。
     *
     * @param dto 旅行偏好 DTO
     * @return 更新后的偏好配置与最新画像摘要
     */
    @PutMapping("/preferences")
    public Result<PreferencesResponse> updatePreferences(@RequestBody(required = false) UserTravelPreferencesDTO dto) {
        return Result.success(recommendationService.updatePreferences(UserContext.getCurrentUserId(), dto));
    }

    private Set<Long> parseLongSet(String csv) {
        if (csv == null || csv.isBlank()) {
            return Collections.emptySet();
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                try {
                    long val = Long.parseLong(trimmed);
                    if (val > 0) {
                        ids.add(val);
                    }
                } catch (NumberFormatException ignored) {
                    // 忽略非数字片段
                }
            }
        }
        return ids;
    }

    private List<String> parseStringList(String csv) {
        if (csv == null || csv.isBlank()) {
            return Collections.emptyList();
        }
        List<String> list = new ArrayList<>();
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                list.add(trimmed);
            }
        }
        return list;
    }
}
