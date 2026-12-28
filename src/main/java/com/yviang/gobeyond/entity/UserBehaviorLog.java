package com.yviang.gobeyond.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户行为日志实体，对应 {@code user_behavior_log} 表。
 *
 * <p>用于记录登录用户（{@code userId}）或匿名访客（{@code visitorId}）在浏览、点击推荐、
 * 搜索、对比、收藏及取消收藏等场景下的隐式反馈，支撑混合推荐引擎构建实时画像与协同过滤矩阵。</p>
 */
@Data
public class UserBehaviorLog {

    /** 主键ID */
    private Long id;

    /** 登录用户ID（匿名访客为 {@code null}） */
    private Long userId;

    /** 匿名访客标识（来源于请求头 {@code X-Visitor-Id}） */
    private String visitorId;

    /** 行为目标类型：{@code tour} / {@code destination} / {@code search} */
    private String targetType;

    /** 目标对象ID（无主体的搜索事件固定为 0） */
    private Long targetId;

    /** 行为类型：{@code view} / {@code click_rec} / {@code search} / {@code compare} / {@code favorite} / {@code unfavorite} / {@code inquiry} / {@code order} */
    private String actionType;

    /** 来源业务场景，如 {@code home} / {@code tours} / {@code tour_detail} / {@code ai} */
    private String sourceScene;

    /** 行为基础权重 */
    private BigDecimal weight;

    /** 扩展元数据（JSON 字符串，如搜索关键词、推荐策略标识等） */
    private String metadata;

    /** 行为发生时间 */
    private LocalDateTime createTime;
}
