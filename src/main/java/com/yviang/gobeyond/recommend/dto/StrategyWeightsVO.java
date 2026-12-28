package com.yviang.gobeyond.recommend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 混合推荐策略生效权重分布（各因子权重之和为 1.0）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StrategyWeightsVO {

    /** 基于内容（CB）权重 */
    private double cb;

    /** 协同过滤（Item-CF）权重 */
    private double cf;

    /** 当季气候（Seasonal）权重 */
    private double seasonal;

    /** 热度口碑（Popularity）权重 */
    private double popularity;

    /** 精选编辑推荐（Featured）权重 */
    private double featured;
}
