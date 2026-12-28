package com.yviang.gobeyond.recommend.engine;

import com.yviang.gobeyond.recommend.dto.ScoreBreakdownVO;
import com.yviang.gobeyond.recommend.dto.StrategyWeightsVO;
import lombok.Builder;
import lombok.Getter;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 可解释推荐理由生成器（自然编辑部人话风格）。
 *
 * <p>严格遵循产品文案红线：</p>
 * <ul>
 *   <li>主推荐理由 {@code reasonText} 单句严格不超过 18 个汉字/字符；</li>
 *   <li>严禁出现“AI”“算法”“大数据”“模型”“匹配度”“%”等冰冷技术词；</li>
 *   <li>视觉语义色 {@code reasonTone}：当季/季节类理由固定为 {@code "accent"}，其余统一为 {@code "brand"}；</li>
 *   <li>补充理由 {@code reasons} 最多 3 条，命中标签 {@code matchTags} 最多 2 个。</li>
 * </ul>
 */
@Component
public class ExplanationGenerator {

    /** 单句推荐理由最大字符数 */
    public static final int MAX_REASON_TEXT_LENGTH = 18;

    /** 最多返回的补充理由条数 */
    public static final int MAX_REASONS = 3;

    /** 最多返回的命中标签数 */
    public static final int MAX_MATCH_TAGS = 2;

    public static final String TONE_ACCENT = "accent";
    public static final String TONE_BRAND = "brand";

    /**
     * 为个性化混合推荐结果生成主理由、补充理由列表、视觉语义色与命中标签。
     *
     * @param candidateFeature 候选线路特征
     * @param profile          用户画像
     * @param anchorFeature    Item-CF 最高贡献历史锚点线路特征（可为空）
     * @param anchorAction     锚点线路的主交互动作（如 {@code favorite}/{@code order}/{@code view}）
     * @param breakdown        各因子得分明细
     * @param weights          当前策略融合权重
     * @param month            目标出行月份（1-12）
     * @return 生成的可解释理由对象
     */
    public ExplanationResult explainHybridTour(TourFeatureExtractor.TourFeature candidateFeature,
                                               ImplicitFeedbackProfiler.UserProfile profile,
                                               TourFeatureExtractor.TourFeature anchorFeature,
                                               String anchorAction,
                                               ScoreBreakdownVO breakdown,
                                               StrategyWeightsVO weights,
                                               int month) {
        double cbContrib = weights.getCb() * breakdown.getContentScore();
        double cfContrib = weights.getCf() * breakdown.getCfScore();
        double seasonalContrib = weights.getSeasonal() * breakdown.getSeasonalScore();
        double popContrib = weights.getPopularity() * breakdown.getPopularityScore();
        double featContrib = weights.getFeatured() * breakdown.getFeaturedScore();

        List<String> matchedTags = findMatchedTags(candidateFeature, profile);
        String topMatchedTag = matchedTags.isEmpty() ? null : matchedTags.get(0);

        boolean budgetMatched = isBudgetMatched(candidateFeature, profile);
        boolean daysMatched = isDaysMatched(candidateFeature, profile);

        // 按贡献度从高到低生成候选因子列表，第一名作为主理由，前 3 名作为 reasons
        List<FactorReason> factorReasons = new ArrayList<>();

        if (cfContrib > 0.0 && breakdown.getCfScore() > 0.05) {
            FactorReason cfReason = buildCfReason(anchorFeature, anchorAction);
            factorReasons.add(new FactorReason(cfReason.code, cfReason.text, TONE_BRAND, cfContrib));
        }

        if (cbContrib > 0.0 && breakdown.getContentScore() > 0.15) {
            FactorReason cbReason = buildCbReason(candidateFeature, topMatchedTag, budgetMatched, daysMatched);
            factorReasons.add(new FactorReason(cbReason.code, cbReason.text, TONE_BRAND, cbContrib));
        }

        if (seasonalContrib > 0.0 && breakdown.getSeasonalScore() >= 0.75) {
            String seasonalText = breakdown.getSeasonalScore() >= 0.92
                    ? "本月正值当地最佳出游季"
                    : month + "月正值当地好风景";
            factorReasons.add(new FactorReason("seasonal_peak", sanitizeLength(seasonalText), TONE_ACCENT, seasonalContrib));
        }

        if (popContrib > 0.0) {
            String popText = candidateFeature.getBayesianRating() >= 4.85
                    ? "高分口碑线，回头客很多"
                    : "近期人气很高的一条口碑线";
            factorReasons.add(new FactorReason("popularity_hot", sanitizeLength(popText), TONE_BRAND, popContrib));
        }

        if (featContrib > 0.0) {
            factorReasons.add(new FactorReason("featured_pick", "编辑部精选的省心纯玩路线", TONE_BRAND, featContrib));
        }

        factorReasons.sort(Comparator.comparingDouble((FactorReason r) -> r.contribution).reversed());

        FactorReason primary = factorReasons.isEmpty()
                ? new FactorReason("featured_pick", "编辑部精选的省心纯玩路线", TONE_BRAND, 1.0)
                : factorReasons.get(0);

        // 组装最多 3 条去重后的自然理由
        LinkedHashSet<String> reasonList = new LinkedHashSet<>();
        reasonList.add(primary.text);
        for (int i = 1; i < factorReasons.size() && reasonList.size() < MAX_REASONS; i++) {
            reasonList.add(factorReasons.get(i).text);
        }
        // 补充天数/预算契合理由（若主理由未覆盖且确实契合）
        if (reasonList.size() < MAX_REASONS && daysMatched && budgetMatched && !"cb_budget_days".equals(primary.code)) {
            reasonList.add(sanitizeLength(candidateFeature.getDurationDays() + "天行程，落在你的预算内"));
        }
        if (reasonList.size() < MAX_REASONS && breakdown.getSeasonalScore() >= 0.85 && !"seasonal_peak".equals(primary.code)) {
            reasonList.add("本月正值当地最佳出游季");
        }

        // 命中标签（最多 2 个）：优先用户偏好命中标签，其次线路核心特色标签
        List<String> finalMatchTags = finalizeMatchTags(matchedTags, candidateFeature.getTags(), breakdown.getSeasonalScore());

        return ExplanationResult.builder()
                .reasonCode(primary.code)
                .reasonText(sanitizeLength(primary.text))
                .reasonTone(primary.tone)
                .reasons(new ArrayList<>(reasonList).subList(0, Math.min(MAX_REASONS, reasonList.size())))
                .matchTags(finalMatchTags)
                .build();
    }

    /**
     * 为「相似线路推荐」生成自然理由与命中标签。
     *
     * @param sourceFeature    当前浏览的基准线路特征
     * @param candidateFeature 候选相似线路特征
     * @param cfSim            协同过滤共现相似度
     * @param month            当前月份
     * @return 推荐理由结果
     */
    public ExplanationResult explainSimilarTour(TourFeatureExtractor.TourFeature sourceFeature,
                                                TourFeatureExtractor.TourFeature candidateFeature,
                                                double cfSim,
                                                int month) {
        List<String> sharedTags = findSharedTags(sourceFeature.getTags(), candidateFeature.getTags());
        boolean sameDest = sourceFeature.getDestinationId() != null
                && sourceFeature.getDestinationId().equals(candidateFeature.getDestinationId());
        boolean similarDays = Math.abs(sourceFeature.getDurationDays() - candidateFeature.getDurationDays()) <= 1;
        boolean similarPrice = Math.abs(sourceFeature.getLogPrice() - candidateFeature.getLogPrice()) <= 0.30;
        double candidateSeason = candidateFeature.getSeasonalVector()[Math.max(0, Math.min(11, month - 1))];

        String code;
        String text;
        String tone = TONE_BRAND;

        if (sameDest) {
            code = "similar_destination";
            String shortDest = shortenPlaceName(candidateFeature.getDestinationName());
            text = similarDays ? "同属" + shortDest + "，天数与节奏相近" : "同属" + shortDest + "，玩法各有亮点";
        } else if (cfSim >= 0.25) {
            code = "cf_cobrowse";
            text = "看过当前线路的旅人也常收藏";
        } else if (!sharedTags.isEmpty() && similarDays) {
            code = "similar_style";
            text = "天数和玩法与当前线路相近";
        } else if (!sharedTags.isEmpty()) {
            code = "similar_tag";
            text = "同样主打" + shortenTag(sharedTags.get(0)) + "，风格相近";
        } else if (similarDays && similarPrice) {
            code = "similar_budget_days";
            text = "天数与预算都和当前线路相近";
        } else if (candidateSeason >= 0.85) {
            code = "seasonal_peak";
            text = "同属本月正适合出发的路线";
            tone = TONE_ACCENT;
        } else {
            code = "similar_style";
            text = "天数和玩法与当前线路相近";
        }

        LinkedHashSet<String> reasons = new LinkedHashSet<>();
        reasons.add(sanitizeLength(text));
        if (!sharedTags.isEmpty() && reasons.size() < MAX_REASONS) {
            reasons.add(sanitizeLength("都包含" + shortenTag(sharedTags.get(0)) + "体验"));
        }
        if (similarDays && similarPrice && reasons.size() < MAX_REASONS) {
            reasons.add(sanitizeLength(candidateFeature.getDurationDays() + "天行程，预算区间相近"));
        }
        if (candidateSeason >= 0.85 && reasons.size() < MAX_REASONS) {
            reasons.add("本月正值当地最佳出游季");
        }

        List<String> matchTags = finalizeMatchTags(sharedTags, candidateFeature.getTags(), candidateSeason);

        return ExplanationResult.builder()
                .reasonCode(code)
                .reasonText(sanitizeLength(text))
                .reasonTone(tone)
                .reasons(new ArrayList<>(reasons).subList(0, Math.min(MAX_REASONS, reasons.size())))
                .matchTags(matchTags)
                .build();
    }

    /**
     * 为「相似目的地推荐」生成自然理由与命中标签。
     *
     * @param sourceDest    当前基准目的地特征
     * @param candidateDest 候选相似目的地特征
     * @return 推荐理由结果
     */
    public ExplanationResult explainSimilarDestination(TourFeatureExtractor.DestinationFeature sourceDest,
                                                       TourFeatureExtractor.DestinationFeature candidateDest) {
        List<String> sharedTags = findSharedTags(sourceDest.getTags(), candidateDest.getTags());
        boolean sameProvince = !sourceDest.getProvince().isEmpty()
                && sourceDest.getProvince().equals(candidateDest.getProvince());
        // 与多模态目的地相似度保持一致：采用季节月度 Jaccard 相似度衡量出游季节契合度
        double seasonSim = TourFeatureExtractor.seasonalMonthJaccard(
                sourceDest.getSeasonalVector(), candidateDest.getSeasonalVector()
        );

        String code;
        String text;
        String tone = TONE_BRAND;

        if (!sharedTags.isEmpty()) {
            code = "similar_dest_tag";
            text = "同样主打" + shortenTag(sharedTags.get(0)) + "风光，气质相近";
        } else if (sameProvince) {
            code = "similar_dest_geo";
            text = "同属" + shortenPlaceName(candidateDest.getProvince()) + "，行程可顺路串联";
        } else if (seasonSim >= 0.70) {
            code = "seasonal_peak";
            text = "最佳出游季节与这里相近";
            tone = TONE_ACCENT;
        } else {
            code = "similar_dest_style";
            text = "游玩节奏与预算区间都很相近";
        }

        List<String> matchTags = finalizeMatchTags(sharedTags, candidateDest.getTags(), 0.0);
        return ExplanationResult.builder()
                .reasonCode(code)
                .reasonText(sanitizeLength(text))
                .reasonTone(tone)
                .reasons(List.of(sanitizeLength(text)))
                .matchTags(matchTags)
                .build();
    }

    /**
     * 生成推荐模块头部自然副标题。
     *
     * @param strategy 策略标识
     * @return 编辑部口吻副标题
     */
    public String buildSubtitle(String strategy) {
        if (strategy == null) {
            return "结合当季风光与高分口碑为你精选";
        }
        return switch (strategy) {
            case "active_hybrid" -> "结合你的浏览收藏与历史行程挑选";
            case "light_hybrid" -> "结合你的旅行偏好与当季风景挑选";
            case "session_hybrid" -> "已按你当前选择的偏好即时调整";
            default -> "结合当季风光与高分口碑为你精选";
        };
    }

    private FactorReason buildCfReason(TourFeatureExtractor.TourFeature anchor, String anchorAction) {
        if (anchor != null && !anchor.getDestinationName().isEmpty()) {
            String dest = shortenPlaceName(anchor.getDestinationName());
            if ("favorite".equals(anchorAction)) {
                return new FactorReason("cf_favorite", sanitizeLength("与你收藏的" + dest + "线风格相近"), TONE_BRAND, 0);
            }
            if ("order".equals(anchorAction)) {
                return new FactorReason("cf_order", sanitizeLength("与你走过的" + dest + "线气质相投"), TONE_BRAND, 0);
            }
            return new FactorReason("cf_behavior", sanitizeLength("喜欢" + dest + "线的旅人也常选"), TONE_BRAND, 0);
        }
        return new FactorReason("cf_behavior", "与你近期偏爱的线路风格相近", TONE_BRAND, 0);
    }

    private FactorReason buildCbReason(TourFeatureExtractor.TourFeature candidate,
                                       String topMatchedTag,
                                       boolean budgetMatched,
                                       boolean daysMatched) {
        if (daysMatched && budgetMatched) {
            return new FactorReason(
                    "cb_budget_days",
                    sanitizeLength(candidate.getDurationDays() + "天行程，落在你的预算内"),
                    TONE_BRAND,
                    0
            );
        }
        if (topMatchedTag != null && !topMatchedTag.isEmpty()) {
            return new FactorReason(
                    "cb_tag",
                    sanitizeLength("贴合你偏爱的" + shortenTag(topMatchedTag) + "主题玩法"),
                    TONE_BRAND,
                    0
            );
        }
        if (daysMatched) {
            return new FactorReason(
                    "cb_days",
                    sanitizeLength(candidate.getDurationDays() + "天节奏刚好契合你的安排"),
                    TONE_BRAND,
                    0
            );
        }
        if (budgetMatched) {
            return new FactorReason("cb_budget", "价位落在你偏好的预算区间", TONE_BRAND, 0);
        }
        return new FactorReason("cb_style", "整体节奏与你偏好的玩法相近", TONE_BRAND, 0);
    }

    private List<String> findMatchedTags(TourFeatureExtractor.TourFeature candidate,
                                         ImplicitFeedbackProfiler.UserProfile profile) {
        if (candidate == null || profile == null || candidate.getTags().isEmpty()) {
            return Collections.emptyList();
        }
        List<String> matched = new ArrayList<>();
        // 优先显式偏好标签命中
        for (String tag : candidate.getTags()) {
            if (profile.getExplicitTagSet().contains(tag)) {
                matched.add(tag);
            }
        }
        // 其次隐式画像高权标签命中
        if (matched.size() < MAX_MATCH_TAGS && !profile.getTagVector().isEmpty()) {
            candidate.getTags().stream()
                    .filter(t -> !matched.contains(t) && profile.getTagVector().containsKey(t))
                    .sorted(Comparator.comparingDouble((String t) -> profile.getTagVector().getOrDefault(t, 0.0)).reversed())
                    .forEach(matched::add);
        }
        return matched.size() > MAX_MATCH_TAGS ? matched.subList(0, MAX_MATCH_TAGS) : matched;
    }

    private List<String> findSharedTags(List<String> tagsA, List<String> tagsB) {
        if (tagsA == null || tagsB == null || tagsA.isEmpty() || tagsB.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> setB = new HashSet<>(tagsB);
        List<String> shared = new ArrayList<>();
        for (String t : tagsA) {
            if (setB.contains(t) && !shared.contains(t)) {
                shared.add(t);
            }
        }
        return shared;
    }

    private List<String> finalizeMatchTags(List<String> primaryMatched, List<String> candidateTags, double seasonalScore) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (primaryMatched != null) {
            for (String t : primaryMatched) {
                if (result.size() >= MAX_MATCH_TAGS) {
                    break;
                }
                result.add(t);
            }
        }
        if (result.size() < MAX_MATCH_TAGS && seasonalScore >= 0.90) {
            result.add("当季推荐");
        }
        if (candidateTags != null) {
            for (String t : candidateTags) {
                if (result.size() >= MAX_MATCH_TAGS) {
                    break;
                }
                result.add(t);
            }
        }
        return new ArrayList<>(result);
    }

    private boolean isBudgetMatched(TourFeatureExtractor.TourFeature candidate,
                                    ImplicitFeedbackProfiler.UserProfile profile) {
        if (candidate == null || profile == null) {
            return false;
        }
        if (profile.getPreferredBudgetLevel() != null && !"all".equalsIgnoreCase(profile.getPreferredBudgetLevel())) {
            return profile.getPreferredBudgetLevel().equalsIgnoreCase(candidate.getPriceTier());
        }
        return profile.getPreferredLogPrice() != null
                && Math.abs(candidate.getLogPrice() - profile.getPreferredLogPrice()) <= 0.28;
    }

    private boolean isDaysMatched(TourFeatureExtractor.TourFeature candidate,
                                  ImplicitFeedbackProfiler.UserProfile profile) {
        if (candidate == null || profile == null) {
            return false;
        }
        if (profile.getPreferredDaysRange() != null && !"all".equalsIgnoreCase(profile.getPreferredDaysRange())) {
            return profile.getPreferredDaysRange().equalsIgnoreCase(candidate.getDaysTier());
        }
        return profile.getPreferredDays() != null
                && Math.abs(candidate.getDurationDays() - profile.getPreferredDays()) <= 1.2;
    }

    private String shortenPlaceName(String place) {
        if (place == null || place.isBlank()) {
            return "精选";
        }
        String cleaned = place.trim()
                .replace("维吾尔自治区", "")
                .replace("壮族自治区", "")
                .replace("自治区", "")
                .replace("省", "")
                .replace("市", "");
        if (cleaned.startsWith("川西")) {
            return "川西";
        }
        if (cleaned.startsWith("新疆")) {
            return "新疆";
        }
        if (cleaned.startsWith("江南")) {
            return "江南";
        }
        return cleaned.length() > 4 ? cleaned.substring(0, 4) : cleaned;
    }

    private String shortenTag(String tag) {
        if (tag == null) {
            return "";
        }
        String trimmed = tag.trim();
        return trimmed.length() > 5 ? trimmed.substring(0, 5) : trimmed;
    }

    private String sanitizeLength(String text) {
        if (text == null || text.isBlank()) {
            return "编辑部精选的省心纯玩路线";
        }
        String trimmed = text.trim();
        if (trimmed.length() <= MAX_REASON_TEXT_LENGTH) {
            return trimmed;
        }
        return trimmed.substring(0, MAX_REASON_TEXT_LENGTH);
    }

    private record FactorReason(String code, String text, String tone, double contribution) {
    }

    /**
     * 推荐理由生成结果不可变对象。
     */
    @Getter
    @Builder
    public static class ExplanationResult {
        private final String reasonCode;
        private final String reasonText;
        private final String reasonTone;
        private final List<String> reasons;
        private final List<String> matchTags;
    }
}
