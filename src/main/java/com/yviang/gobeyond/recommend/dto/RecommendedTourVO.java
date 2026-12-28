package com.yviang.gobeyond.recommend.dto;

import com.yviang.gobeyond.entity.Tour;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * 单条推荐线路响应视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecommendedTourVO {

    /** 旅游线路完整实体（含目的地名与关联标签） */
    private Tour tour;

    /** 综合匹配得分（范围 [0, 1]，保留 4 位小数） */
    private double matchScore;

    /** 生效策略标识：{@code cold_start} / {@code session_hybrid} / {@code light_hybrid} / {@code active_hybrid} / {@code similar_tour} */
    private String strategy;

    /** 主推荐理由编码，用于前端图标或分析统计 */
    private String reasonCode;

    /** 单句自然编辑部推荐理由（严格不超过 18 字） */
    private String reasonText;

    /** 推荐理由视觉语义色：季节类固定为 {@code accent}，其余为 {@code brand} */
    private String reasonTone;

    /** 补充推荐理由列表（最多 3 条） */
    @Builder.Default
    private List<String> reasons = Collections.emptyList();

    /** 命中的核心亮点/偏好标签（最多 2 个） */
    @Builder.Default
    private List<String> matchTags = Collections.emptyList();

    /** 各推荐因子的得分明细 */
    private ScoreBreakdownVO scoreBreakdown;

    /** 当前策略使用的融合权重 */
    private StrategyWeightsVO weights;
}
