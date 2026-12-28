package com.yviang.gobeyond.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户收藏实体，对应 {@code user_favorite} 表。
 *
 * <p>通过唯一键 {@code uk_user_target(user_id, target_type, target_id)} 保证同一用户对同一
 * 线路或目的地的收藏幂等唯一。</p>
 */
@Data
public class UserFavorite {

    /** 主键ID */
    private Long id;

    /** 所属用户ID */
    private Long userId;

    /** 收藏目标类型：{@code tour} 或 {@code destination} */
    private String targetType;

    /** 收藏目标ID */
    private Long targetId;

    /** 收藏创建时间 */
    private LocalDateTime createTime;
}
