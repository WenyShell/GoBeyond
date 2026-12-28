package com.yviang.gobeyond.recommend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 单条推荐线路的分项得分拆解，便于前端调试视图、测试断言与可解释性审计。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScoreBreakdownVO {

    /** 内容特征匹配得分 [0, 1] */
    private double contentScore;

    /** 协同过滤得分 [0, 1] */
    private double cfScore;

    /** 当季气候适配得分 [0, 1] */
    private double seasonalScore;

    /** 热度与口碑得分 [0, 1] */
    private double popularityScore;

    /** 精选排序与运营基础得分 [0, 1] */
    private double featuredScore;

    /** 已购线路降权系数（未购为 1.0，已支付/已完成默认为 0.35） */
    private double bookedPenalty;

    /** 加权融合并应用已购降权后的综合得分 [0, 1] */
    private double finalScore;
}
