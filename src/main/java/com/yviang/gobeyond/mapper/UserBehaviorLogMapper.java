package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.UserBehaviorLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户行为日志数据访问接口，对应 {@code user_behavior_log} 表。
 *
 * <p>提供行为写入、30 分钟防刷去重查询以及推荐快照全量加载能力。</p>
 */
@Mapper
public interface UserBehaviorLogMapper {

    /**
     * 新增一条用户行为日志。
     *
     * @param log 行为日志实体
     * @return 受影响行数
     */
    int insert(UserBehaviorLog log);

    /**
     * 统计指定主体在给定时间之后是否已有相同行为记录（用于 {@code view} 30 分钟去重防刷）。
     *
     * @param userId     登录用户ID（匿名时为 {@code null}）
     * @param visitorId  匿名访客ID（登录用户场景可为 {@code null}）
     * @param targetType 目标类型
     * @param targetId   目标ID
     * @param actionType 行为类型
     * @param since      去重起始时间（含）
     * @return 命中记录数
     */
    int countRecentBehavior(@Param("userId") Long userId,
                            @Param("visitorId") String visitorId,
                            @Param("targetType") String targetType,
                            @Param("targetId") Long targetId,
                            @Param("actionType") String actionType,
                            @Param("since") LocalDateTime since);

    /**
     * 查询指定用户的全部行为日志（按时间倒序）。
     *
     * @param userId 用户ID
     * @return 行为日志列表
     */
    List<UserBehaviorLog> selectByUserId(@Param("userId") Long userId);

    /**
     * 查询指定匿名访客的全部行为日志（按时间倒序）。
     *
     * @param visitorId 访客ID
     * @return 行为日志列表
     */
    List<UserBehaviorLog> selectByVisitorId(@Param("visitorId") String visitorId);

    /**
     * 查询用于构建推荐引擎快照的近期行为日志（按时间倒序）。
     *
     * @param since 起始时间（为 {@code null} 时加载全部）
     * @return 行为日志列表
     */
    List<UserBehaviorLog> selectRecentForRecommendation(@Param("since") LocalDateTime since);
}
