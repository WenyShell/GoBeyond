package com.yviang.gobeyond.recommend.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.Map;

/**
 * 用户行为埋点上报请求 DTO。
 *
 * <p>忽略未知字段（严禁信任请求体中的 {@code userId}，用户归属仅由服务端 {@code UserContext} 决定）。</p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class BehaviorEventRequest {

    /** 目标类型白名单：{@code tour} / {@code destination} / {@code search} */
    private String targetType;

    /** 目标对象ID（{@code search} 类型允许为 {@code null} 或 0） */
    private Long targetId;

    /** 行为类型白名单：{@code view} / {@code click_rec} / {@code compare} / {@code search} */
    private String actionType;

    /** 来源业务场景，如 {@code home} / {@code tours} / {@code tour_detail} / {@code destination_detail} / {@code ai} */
    private String sourceScene;

    /** 可选扩展元数据（如搜索关键词、对比目标等） */
    private Map<String, Object> metadata;
}
