package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.UserFavorite;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 用户收藏数据访问接口，对应 {@code user_favorite} 表。
 *
 * <p>支持幂等写入（{@code INSERT IGNORE}）、取消收藏、按用户查询与推荐引擎全量快照加载。</p>
 */
@Mapper
public interface UserFavoriteMapper {

    /**
     * 按用户与目标查询单条收藏记录。
     *
     * @param userId     用户ID
     * @param targetType 收藏目标类型（{@code tour} / {@code destination}）
     * @param targetId   收藏目标ID
     * @return 收藏记录，不存在时返回 {@code null}
     */
    UserFavorite selectByUserAndTarget(@Param("userId") Long userId,
                                       @Param("targetType") String targetType,
                                       @Param("targetId") Long targetId);

    /**
     * 查询指定用户的收藏列表（可按 {@code targetType} 筛选，按收藏时间倒序）。
     *
     * @param userId     用户ID
     * @param targetType 可选目标类型过滤，为 {@code null} 时返回全部分类
     * @return 收藏记录列表
     */
    List<UserFavorite> selectByUserId(@Param("userId") Long userId,
                                      @Param("targetType") String targetType);

    /**
     * 查询全部收藏记录，供推荐引擎构建协同过滤共现矩阵。
     *
     * @return 全量收藏记录列表
     */
    List<UserFavorite> selectAllForRecommendation();

    /**
     * 幂等插入单条收藏记录（依赖 {@code uk_user_target} 唯一键实现 {@code INSERT IGNORE}）。
     *
     * @param favorite 收藏实体
     * @return 新增行数（已存在时返回 0）
     */
    int insertIgnore(UserFavorite favorite);

    /**
     * 删除指定用户对某目标的收藏记录。
     *
     * @param userId     用户ID
     * @param targetType 收藏目标类型
     * @param targetId   收藏目标ID
     * @return 删除行数
     */
    int deleteByUserAndTarget(@Param("userId") Long userId,
                              @Param("targetType") String targetType,
                              @Param("targetId") Long targetId);

    /**
     * 统计指定用户的收藏总数。
     *
     * @param userId 用户ID
     * @return 收藏总数
     */
    int countByUserId(@Param("userId") Long userId);

    /**
     * 统计指定目标被收藏的总次数。
     *
     * @param targetType 目标类型
     * @param targetId   目标ID
     * @return 被收藏次数
     */
    int countByTarget(@Param("targetType") String targetType,
                      @Param("targetId") Long targetId);
}
