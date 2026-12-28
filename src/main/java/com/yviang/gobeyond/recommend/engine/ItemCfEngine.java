package com.yviang.gobeyond.recommend.engine;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 改进型基于物品的协同过滤引擎（Improved Item-CF + 稀疏场景硬熔断）。
 *
 * <p>核心数学设计与稳定性保障：</p>
 * <ul>
 *   <li><b>双硬门控熔断（Circuit Breaker）</b>：全站有效交互用户数必须 {@code >= 5} 且物品对共现次数
 *       {@code c_ij >= 2}，否则协同过滤相似度强制归零（交由 {@link HybridRecommender} 将 CF 权重按比例
 *       平滑重分配至 Content 与 Prior，彻底避免单用户偶然共现污染排序）；</li>
 *   <li><b>IUF 活跃度惩罚</b>：对交互线路数极多的活跃用户按 {@code 1 / ln(1 + |N(u)|)} 降权，
 *       削弱高频泛浏览用户对物品相似度的噪声拉偏；</li>
 *   <li><b>Shrinkage 共现收缩（{@code beta = 5.0}）</b>：对有效共现次数 {@code c_ij >= 2} 乘以收缩系数
 *       {@code c_ij / (c_ij + 5.0)}，在小样本交互稀疏环境下稳健压制虚高相似度。</li>
 * </ul>
 *
 * <p>本组件无状态、线程安全，训练产物 {@link ItemCfModel} 为只读不可变快照对象。</p>
 */
@Component
public class ItemCfEngine {

    /** 全站启用 Item-CF 的最小有效交互用户数硬门控 */
    public static final int MIN_ACTIVE_USERS = 5;

    /** 物品对进入相似度矩阵的最小共同交互次数硬门控 c_ij >= 2 */
    public static final int MIN_CO_OCCURRENCE = 2;

    /**
     * Shrinkage 共现收缩平滑超参 beta = 5.0。
     * 选值依据：c_ij = 2 时收缩系数为 2/7 ≈ 0.286，c_ij = 5 时为 0.50，
     * 有效平衡小样本共现置信度与泛化稳定性。
     */
    public static final double SHRINKAGE_BETA = 5.0;

    /** 防止极微弱原始 CF 得分被归一化放大的最小缩放底数 */
    private static final double MIN_NORM_SCALE = 0.25;

    /**
     * 基于全站用户-线路加权交互矩阵训练 Item-CF 相似度模型（内置用户规模与共现双硬门控）。
     *
     * @param userItemMatrix {@code actorKey -> (tourId -> weight)} 交互矩阵
     * @return 只读不可变的 {@link ItemCfModel}
     */
    public ItemCfModel buildModel(Map<String, Map<Long, Double>> userItemMatrix) {
        if (userItemMatrix == null || userItemMatrix.isEmpty()) {
            return new ItemCfModel(Collections.emptyMap(), 0, false);
        }

        // 先清洗有效交互用户并统计全站有效交互用户数（至少有 1 条正有限权重交互的用户）
        List<List<Map.Entry<Long, Double>>> validUserRows = new ArrayList<>();
        for (Map<Long, Double> items : userItemMatrix.values()) {
            if (items == null || items.isEmpty()) {
                continue;
            }
            List<Map.Entry<Long, Double>> validEntries = new ArrayList<>();
            for (Map.Entry<Long, Double> e : items.entrySet()) {
                if (e.getKey() != null && e.getValue() != null
                        && Double.isFinite(e.getValue()) && e.getValue() > 0.0) {
                    validEntries.add(e);
                }
            }
            if (!validEntries.isEmpty()) {
                validUserRows.add(validEntries);
            }
        }

        int activeUserCount = validUserRows.size();
        // 硬门控 1：全站有效交互用户数不足 5 人时直接熔断，避免极稀疏图谱产生噪声共现
        if (activeUserCount < MIN_ACTIVE_USERS) {
            return new ItemCfModel(Collections.emptyMap(), activeUserCount, false);
        }

        // 统计每个物品的 IUF 加权范数：norm(i) = sum_u iuf(u) * w_{u,i}
        Map<Long, Double> itemNorms = new HashMap<>();
        // 共现加权分子：num(i, j) = sum_u iuf(u) * sqrt(w_{u,i} * w_{u,j})
        Map<Long, Map<Long, Double>> coWeight = new HashMap<>();
        // 共同交互用户计数：coCount(i, j)
        Map<Long, Map<Long, Integer>> coCount = new HashMap<>();

        for (List<Map.Entry<Long, Double>> validEntries : validUserRows) {
            int userItemCount = validEntries.size();
            // IUF 惩罚系数：1 / ln(1 + |N(u)|)，降权高频泛浏览活跃用户
            double iuf = 1.0 / Math.log(1.0 + userItemCount);

            for (Map.Entry<Long, Double> e : validEntries) {
                itemNorms.merge(e.getKey(), iuf * e.getValue(), Double::sum);
            }

            // 至少交互 2 条线路才产生共现边
            if (userItemCount < 2) {
                continue;
            }
            for (int a = 0; a < userItemCount; a++) {
                Long itemI = validEntries.get(a).getKey();
                double wI = validEntries.get(a).getValue();
                for (int b = a + 1; b < userItemCount; b++) {
                    Long itemJ = validEntries.get(b).getKey();
                    double wJ = validEntries.get(b).getValue();
                    double contrib = iuf * Math.sqrt(wI * wJ);

                    coWeight.computeIfAbsent(itemI, k -> new HashMap<>()).merge(itemJ, contrib, Double::sum);
                    coWeight.computeIfAbsent(itemJ, k -> new HashMap<>()).merge(itemI, contrib, Double::sum);

                    coCount.computeIfAbsent(itemI, k -> new HashMap<>()).merge(itemJ, 1, Integer::sum);
                    coCount.computeIfAbsent(itemJ, k -> new HashMap<>()).merge(itemI, 1, Integer::sum);
                }
            }
        }

        // 计算最终 Shrinkage(beta = 5.0) 收缩后的物品相似度矩阵，并执行 c_ij >= 2 硬门控
        Map<Long, Map<Long, Double>> similarityMatrix = new HashMap<>();
        for (Map.Entry<Long, Map<Long, Double>> entry : coWeight.entrySet()) {
            Long itemI = entry.getKey();
            double normI = itemNorms.getOrDefault(itemI, 0.0);
            if (normI <= 0.0) {
                continue;
            }
            Map<Long, Double> neighbors = new HashMap<>();
            Map<Long, Integer> counts = coCount.getOrDefault(itemI, Collections.emptyMap());
            for (Map.Entry<Long, Double> pair : entry.getValue().entrySet()) {
                Long itemJ = pair.getKey();
                double normJ = itemNorms.getOrDefault(itemJ, 0.0);
                int c = counts.getOrDefault(itemJ, 0);
                // 硬门控 2：共现次数 c_ij < 2 直接置零，严防单人偶发共现干扰
                if (normJ <= 0.0 || c < MIN_CO_OCCURRENCE) {
                    continue;
                }
                double rawSim = pair.getValue() / Math.sqrt(normI * normJ);
                double shrinkage = c / (c + SHRINKAGE_BETA);
                double finalSim = TourFeatureExtractor.clamp01(shrinkage * rawSim);
                if (finalSim > 0.0) {
                    neighbors.put(itemJ, finalSim);
                }
            }
            if (!neighbors.isEmpty()) {
                similarityMatrix.put(itemI, Collections.unmodifiableMap(neighbors));
            }
        }

        return new ItemCfModel(Collections.unmodifiableMap(similarityMatrix), activeUserCount, true);
    }

    /**
     * 基于用户历史交互线路权重，计算全量候选集合中每条线路的归一化协同过滤得分与最佳触发锚点线路。
     *
     * <p>若模型已熔断（全站有效用户数 {@code < 5}）或无任何有效共现（{@code c_ij < 2}），
     * 返回空映射，由上层引擎将 CF 权重按比例重分配至 Content 与 Prior。</p>
     *
     * @param model            Item-CF 相似度模型
     * @param userTourWeights  目标用户历史交互线路及其衰减权重
     * @param candidateTourIds 全量有效候选线路ID集合（应在过滤 excludeIds 之前传入以防归一化漂移）
     * @return {@code tourId -> CfScoreResult}（包含归一化得分 [0, 1] 与主贡献锚点线路ID）
     */
    public Map<Long, CfScoreResult> scoreCandidates(ItemCfModel model,
                                                    Map<Long, Double> userTourWeights,
                                                    Collection<Long> candidateTourIds) {
        if (model == null || !model.isEnabled() || userTourWeights == null || userTourWeights.isEmpty()
                || candidateTourIds == null || candidateTourIds.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<Long, Double> rawScores = new HashMap<>();
        Map<Long, Long> topAnchorByCandidate = new HashMap<>();
        double maxRaw = 0.0;

        for (Long candidateId : candidateTourIds) {
            if (candidateId == null) {
                continue;
            }
            double sum = 0.0;
            Long bestAnchor = null;
            double bestContrib = 0.0;

            for (Map.Entry<Long, Double> hist : userTourWeights.entrySet()) {
                Long histTourId = hist.getKey();
                Double histWeightObj = hist.getValue();
                if (histTourId == null || histTourId.equals(candidateId)
                        || histWeightObj == null || !Double.isFinite(histWeightObj) || histWeightObj <= 0.0) {
                    continue;
                }
                double sim = model.similarity(histTourId, candidateId);
                if (sim <= 0.0) {
                    continue;
                }
                double contrib = sim * histWeightObj;
                sum += contrib;
                if (contrib > bestContrib) {
                    bestContrib = contrib;
                    bestAnchor = histTourId;
                }
            }

            if (sum > 0.0 && Double.isFinite(sum)) {
                rawScores.put(candidateId, sum);
                if (bestAnchor != null) {
                    topAnchorByCandidate.put(candidateId, bestAnchor);
                }
                if (sum > maxRaw) {
                    maxRaw = sum;
                }
            }
        }

        if (rawScores.isEmpty()) {
            return Collections.emptyMap();
        }

        double denom = Math.max(MIN_NORM_SCALE, maxRaw);
        Map<Long, CfScoreResult> result = new HashMap<>();
        for (Map.Entry<Long, Double> entry : rawScores.entrySet()) {
            double norm = TourFeatureExtractor.clamp01(entry.getValue() / denom);
            result.put(entry.getKey(), new CfScoreResult(norm, entry.getValue(), topAnchorByCandidate.get(entry.getKey())));
        }
        return result;
    }

    /**
     * 只读 Item-CF 物品相似度模型快照。
     */
    public static class ItemCfModel {
        private final Map<Long, Map<Long, Double>> similarityMatrix;
        private final int activeUserCount;
        private final boolean enabled;

        public ItemCfModel(Map<Long, Map<Long, Double>> similarityMatrix) {
            this(similarityMatrix,
                    (similarityMatrix == null || similarityMatrix.isEmpty()) ? 0 : MIN_ACTIVE_USERS,
                    similarityMatrix != null && !similarityMatrix.isEmpty());
        }

        public ItemCfModel(Map<Long, Map<Long, Double>> similarityMatrix, int activeUserCount, boolean enabled) {
            this.similarityMatrix = similarityMatrix == null ? Collections.emptyMap() : similarityMatrix;
            this.activeUserCount = Math.max(0, activeUserCount);
            this.enabled = enabled;
        }

        /**
         * 全站参与构建模型的有效交互用户数。
         */
        public int getActiveUserCount() {
            return activeUserCount;
        }

        /**
         * 协同过滤是否通过全站有效用户数硬门控（{@code activeUserCount >= 5}）。
         */
        public boolean isEnabled() {
            return enabled;
        }

        /**
         * 查询两条线路之间的收缩协同过滤相似度。
         *
         * @param tourIdA 线路 A
         * @param tourIdB 线路 B
         * @return 相似度 [0, 1]，熔断或无有效共现返回 0.0
         */
        public double similarity(Long tourIdA, Long tourIdB) {
            if (!enabled || tourIdA == null || tourIdB == null || tourIdA.equals(tourIdB)) {
                return 0.0;
            }
            Map<Long, Double> row = similarityMatrix.get(tourIdA);
            if (row == null) {
                return 0.0;
            }
            return row.getOrDefault(tourIdB, 0.0);
        }

        /**
         * 获取指定线路的全部共现邻域相似度映射。
         *
         * @param tourId 线路ID
         * @return 邻居线路相似度映射
         */
        public Map<Long, Double> neighbors(Long tourId) {
            if (!enabled || tourId == null) {
                return Collections.emptyMap();
            }
            return similarityMatrix.getOrDefault(tourId, Collections.emptyMap());
        }
    }

    /**
     * 单条候选线路的 Item-CF 打分结果与最高贡献历史锚点。
     */
    @Getter
    @AllArgsConstructor
    public static class CfScoreResult {
        /** 归一化协同过滤得分 [0, 1] */
        private final double normalizedScore;
        /** 未归一化原始得分 */
        private final double rawScore;
        /** 触发推荐的最强历史关联线路ID（用于生成可解释推荐理由） */
        private final Long anchorTourId;
    }
}
