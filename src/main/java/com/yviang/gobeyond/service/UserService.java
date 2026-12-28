package com.yviang.gobeyond.service;

import com.yviang.gobeyond.dto.LoginRequest;
import com.yviang.gobeyond.dto.LoginResponse;
import com.yviang.gobeyond.dto.RegisterRequest;
import com.yviang.gobeyond.entity.User;

import java.util.List;

/**
 * 用户服务接口
 */
public interface UserService {
    
    /**
     * 用户登录
     */
    LoginResponse login(LoginRequest loginRequest);
    
    /**
     * 用户注册
     */
    LoginResponse register(RegisterRequest registerRequest);
    
    /**
     * 根据ID获取用户
     */
    User getById(Long id);
    
    /**
     * 获取当前用户
     */
    User getCurrentUser();
    
    /**
     * 更新用户信息
     */
    User updateUserInfo(User user);

    /**
     * 修改密码
     */
    boolean changePassword(Long userId, String oldPassword, String newPassword);

    /**
     * 发送重置密码验证码
     */
    void sendResetPasswordCode(String email);

    /**
     * 携带客户端 IP 发送重置密码验证码，用于 IP 维度频控
     */
    default void sendResetPasswordCode(String email, String clientIp) {
        sendResetPasswordCode(email);
    }

    /**
     * 重置密码
     */
    boolean resetPassword(String email, String code, String newPassword);

    /**
     * 携带客户端 IP 重置密码，用于错误尝试频控
     */
    default boolean resetPassword(String email, String code, String newPassword, String clientIp) {
        return resetPassword(email, code, newPassword);
    }
}