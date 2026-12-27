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
}
