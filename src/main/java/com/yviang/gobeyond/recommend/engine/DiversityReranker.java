package com.yviang.gobeyond.recommend.engine;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 推荐结果多样性重排器（尺度对齐 MMR + 分场景 lambda + Top-6 同目的地限流）。
 *
 * <p>核心数学设计：</p>
 * <ol>
 *   <li><b>候选池相关性 Min-Max 尺度对齐</b>：进入 MMR 重排前，将候选池原始相关性得分 {@code Rel(i)}
 *       线性归一化至 {@code [0, 1]}，与相似度项 {@code sim(i, s) in [0, 1]} 保持同一量纲，避免小目录中
 *       相关性跨度偏窄时被多样性惩罚项淹没；若全部得分相等或跨度 {@code < 1e-9}，统一退化为 {@code 0.5}，
 *       严防除零与 {@code NaN}；</li>
 *   <li><b>分场景平衡系数 lambda</b>：
 *       <ul>
 *         <li>个性化首页：{@code LAMBDA_PERSONALIZED_HOME = 0.75}（相关性优先兼顾适度探索）；</li>
 *         <li>冷启动 / 换一组（refresh / excludeIds 非空）：{@code LAMBDA_EXPLORE_REFRESH = 0.62}（提升探索多样性）；</li>
 *         <li>相似线路：{@code LAMBDA_SIMILAR_TOUR = 0.85}（强相关性锚定，仅去除高度同质重复）。</li>
 *       </ul>
 *   </li>
 *   <li><b>Top-6 同目的地硬约束与自动放宽</b>：前 6 条中同一目的地最多出现 2 条；当候选池目的地不足以填满
 *       {@code limit} 时自动放宽约束以保证返回条数完整。</li>
 * </ol>
 */
@Component
public class DiversityReranker {

    /** 个性化首页场景 MMR 平衡系数 lambda = 0.75 */
    public static final double LAMBDA_PERSONALIZED_HOME = 0.75;

    /** 冷启动 / 换一组（探索刷新）场景 MMR 平衡系数 lambda = 0.62 */
    public static final double LAMBDA_EXPLORE_REFRESH = 0.62;

    /** 相似线路场景 MMR 平衡系数 lambda = 0.85 */
    public static final double LAMBDA_SIMILAR_TOUR = 0.85;

    /** 默认 MMR 平衡系数（对齐个性化首页 0.75） */
    public static final double DEFAULT_LAMBDA = LAMBDA_PERSONALIZED_HOME;

    /** Top-6 窗口内同目的地最大允许条数 */
    public static final int TOP_WINDOW_SIZE = 6;

    /** 同目的地最大条数硬约束 */
    public static final int MAX_PER_DESTINATION_IN_TOP = 2;

    /** 相关性 Min-Max 归一化退化阈值：跨度小于 1e-9 时退化为 0.5 */
    private static final double MIN_NORM_SPAN = 1e-9;

    private final TourFeatureExtractor featureExtractor;

    public DiversityReranker(TourFeatureExtractor featureExtractor) {
        this.featureExtractor = featureExtractor;
    }

    /**
     * 对候选打分列表执行默认参数（{@code lambda = 0.75}）的尺度对齐 MMR 多样性重排与 Top-6 同目的地限流。
     *
     * @param candidates 候选列表（需已含相关性得分）
     * @param features   线路内容特征映射，用于计算候选两两相似度
     * @param limit      最终返回条数
     * @param <T>        候选项携带的业务上下文类型
     * @return 重排后的有序列表（长度不超过 {@code limit}）
     */
    public <T> List<RankedCandidate<T>> rerank(List<RankedCandidate<T>> candidates,
                                               Map<Long, TourFeatureExtractor.TourFeature> features,
                                               int limit) {
        return rerank(candidates, features, limit, DEFAULT_LAMBDA, MAX_PER_DESTINATION_IN_TOP);
    }

    /**
     * 可配置超参的尺度对齐 MMR 多样性重排入口，支持分场景 lambda 与单元测试精确覆盖。
     *
     * @param candidates         候选打分列表
     * @param features           线路内容特征映射
     * @param limit              返回条数上限
     * @param lambda             MMR 平衡系数（越大越偏重相关性，自动钳位至 [0, 1]）
     * @param maxPerDestInTopSix Top-6 窗口内同目的地最大条数
     * @param <T>                候选项携带的业务上下文类型
     * @return 重排后的有序列表
     */
    public <T> List<RankedCandidate<T>> rerank(List<RankedCandidate<T>> candidates,
                                               Map<Long, TourFeatureExtractor.TourFeature> features,
                                               int limit,
                                               double lambda,
                                               int maxPerDestInTopSix) {
        if (candidates == null || candidates.isEmpty() || limit <= 0) {
            return Collections.emptyList();
        }

        double safeLambda = Double.isFinite(lambda)
                ? Math.max(0.0, Math.min(1.0, lambda))
                : DEFAULT_LAMBDA;

        // 过滤空元素并按初始相关性倒序、tourId 升序稳定排序（确保同分场景 100% 确定性）
        List<RankedCandidate<T>> validCandidates = new ArrayList<>(candidates.size());
        for (RankedCandidate<T> c : candidates) {
            if (c != null) {
                validCandidates.add(c);
            }
        }
        if (validCandidates.isEmpty()) {
            return Collections.emptyList();
        }

        validCandidates.sort(Comparator.comparingDouble((RankedCandidate<T> c) -> safeFinite(c.getRelevanceScore())).reversed()
                .thenComparing(c -> c.getTourId() == null ? Long.MAX_VALUE : c.getTourId()));

        // 进入 MMR 前强制对候选池相关性 Rel(i) 做 [0, 1] Min-Max 归一化（全相等或跨度 < 1e-9 时退化为 0.5）
        double minRel = Double.POSITIVE_INFINITY;
        double maxRel = Double.NEGATIVE_INFINITY;
        for (RankedCandidate<T> c : validCandidates) {
            double r = safeFinite(c.getRelevanceScore());
            if (r < minRel) {
                minRel = r;
            }
            if (r > maxRel) {
                maxRel = r;
            }
        }
        double span = maxRel - minRel;

        List<NormalizedCandidate<T>> remaining = new ArrayList<>(validCandidates.size());
        for (RankedCandidate<T> c : validCandidates) {
            double raw = safeFinite(c.getRelevanceScore());
            double normRel = span < MIN_NORM_SPAN
                    ? 0.5
                    : TourFeatureExtractor.clamp01((raw - minRel) / span);
            remaining.add(new NormalizedCandidate<>(c, normRel));
        }

        int targetCount = Math.min(limit, remaining.size());
        List<RankedCandidate<T>> selected = new ArrayList<>(targetCount);
        Map<Long, Integer> topWindowDestCounts = new HashMap<>();

        while (selected.size() < targetCount && !remaining.isEmpty()) {
            boolean enforceDestCap = selected.size() < TOP_WINDOW_SIZE && maxPerDestInTopSix > 0;
            int bestIndex = pickBestCandidateIndex(
                    remaining, selected, features, safeLambda, enforceDestCap, topWindowDestCounts, maxPerDestInTopSix
            );

            // 若严格同目的地约束下无可选候选，则自动放宽约束以填满目标条数
            if (bestIndex < 0 && enforceDestCap) {
                bestIndex = pickBestCandidateIndex(
                        remaining, selected, features, safeLambda, false, topWindowDestCounts, maxPerDestInTopSix
                );
            }
            if (bestIndex < 0) {
                break;
            }

            RankedCandidate<T> chosen = remaining.remove(bestIndex).candidate;
            if (selected.size() < TOP_WINDOW_SIZE && chosen.getDestinationId() != null) {
                topWindowDestCounts.merge(chosen.getDestinationId(), 1, Integer::sum);
            }
            selected.add(chosen);
        }

        return selected;
    }

    private <T> int pickBestCandidateIndex(List<NormalizedCandidate<T>> remaining,
                                           List<RankedCandidate<T>> selected,
                                           Map<Long, TourFeatureExtractor.TourFeature> features,
                                           double lambda,
                                           boolean enforceDestCap,
                                           Map<Long, Integer> topWindowDestCounts,
                                           int maxPerDest) {
        int bestIdx = -1;
        double bestMmr = Double.NEGATIVE_INFINITY;

        for (int i = 0; i < remaining.size(); i++) {
            NormalizedCandidate<T> nc = remaining.get(i);
            RankedCandidate<T> cand = nc.candidate;
            if (enforceDestCap && cand.getDestinationId() != null) {
                int currentCount = topWindowDestCounts.getOrDefault(cand.getDestinationId(), 0);
                if (currentCount >= maxPerDest) {
                    continue;
                }
            }

            double maxSim = 0.0;
            if (!selected.isEmpty()) {
                TourFeatureExtractor.TourFeature candFeature = features != null ? features.get(cand.getTourId()) : null;
                for (RankedCandidate<T> chosen : selected) {
                    TourFeatureExtractor.TourFeature chosenFeature = features != null ? features.get(chosen.getTourId()) : null;
                    double sim = featureExtractor.computeTourSimilarity(candFeature, chosenFeature);
                    if (Double.isFinite(sim) && sim > maxSim) {
                        maxSim = sim;
                    }
                }
            }

            // 首条直接取最高相关项（remaining 已按原始分降序、tourId 升序排好，平手严格确定性）
            double mmr = selected.isEmpty()
                    ? nc.normalizedRelevance
                    : lambda * nc.normalizedRelevance - (1.0 - lambda) * maxSim;

            if (mmr > bestMmr) {
                bestMmr = mmr;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private static double safeFinite(double v) {
        return Double.isFinite(v) ? v : 0.0;
    }

    private record NormalizedCandidate<T>(RankedCandidate<T> candidate, double normalizedRelevance) {
    }

    /**
     * 供重排器处理的通用候选封装。
     *
     * @param <T> 关联上下文载荷类型
     */
    @Getter
    @AllArgsConstructor
    public static class RankedCandidate<T> {
        private final Long tourId;
        private final Long destinationId;
        private final double relevanceScore;
        private final T payload;
    }
}
