package com.yviang.gobeyond.mapper;

import com.yviang.gobeyond.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 用户Mapper接口
 */
@Mapper
public interface UserMapper {

    /**
     * 根据ID查询用户
     */
    User selectById(Long id);

    /**
     * 根据用户名查询用户
     */
    User selectByUsername(String username);

    /**
     * 根据邮箱查询用户
     */
    User selectByEmail(String email);

    /**
     * 根据手机号查询用户
     */
    User selectByPhone(String phone);

    /**
     * 根据账号查询用户(用户名/邮箱/手机号)
     */
    User selectByAccount(@Param("account") String account);

    /**
     * 查询所有用户
     */
    List<User> selectAll();

    /**
     * 插入用户
     */
    int insert(User user);

    /**
     * 更新用户
     */
    int update(User user);

/**
 * 根据ID删除用户
 */
int deleteById(Long id);

/**
 * 根据ID查询用户
 */
User findById(Long id);

    /**
     * 检查用户名是否存在
     */
    int countByUsername(String username);

    /**
     * 检查邮箱是否存在
     */
    int countByEmail(String email);

    /**
     * 检查手机号是否存在
     */
    int countByPhone(String phone);

    /**
     * 显式更新用户旅行偏好 JSON 字段（允许传入 {@code null} 以清空偏好）。
     *
     * @param id          用户ID
     * @param preferences 偏好 JSON 字符串，或 {@code null} 表示清空
     * @return 受影响行数
     */
    int updatePreferences(@Param("id") Long id, @Param("preferences") String preferences);
}
