package com.yviang.gobeyond.controller;

import com.yviang.gobeyond.common.CaptchaUtil;
import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.dto.LoginRequest;
import com.yviang.gobeyond.dto.LoginResponse;
import com.yviang.gobeyond.dto.RegisterRequest;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;


/**
 * 用户控制器
 */
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@CrossOrigin
@Validated
public class UserController {

    private final UserService userService;
    private final CaptchaUtil captchaUtil;

    /**
     * 用户登录
     */
    @PostMapping("/login")
    public Result<LoginResponse> login(@RequestBody LoginRequest loginRequest) {
        try {
            // 验证码校验（如果提供了验证码）
            if (loginRequest.getCaptcha() != null && loginRequest.getCaptchaUuid() != null) {
                if (!captchaUtil.verifyCaptcha(loginRequest.getCaptchaUuid(), loginRequest.getCaptcha())) {
                    return Result.error("验证码错误");
                }
            }
            
            LoginResponse loginResponse = userService.login(loginRequest);
            if (loginResponse == null) {
                return Result.error("用户名或密码错误");
            }
            return Result.success(loginResponse);
        } catch (Exception e) {
            return Result.error("登录失败：" + e.getMessage());
        }
    }

    /**
     * 用户注册
     */
    @PostMapping("/register")
    public Result<LoginResponse> register(@RequestBody RegisterRequest registerRequest) {
        try {
            // 验证码校验
            if (registerRequest.getCaptcha() == null || registerRequest.getCaptchaUuid() == null) {
                return Result.error("请输入验证码");
            }
            if (!captchaUtil.verifyCaptcha(registerRequest.getCaptchaUuid(), registerRequest.getCaptcha())) {
                return Result.error("验证码错误");
            }
            
            LoginResponse loginResponse = userService.register(registerRequest);
            return Result.success(loginResponse);
        } catch (Exception e) {
            return Result.error("注册失败：" + e.getMessage());
        }
    }

    /**
     * 获取用户信息
     */
    @GetMapping("/profile")
    public Result<User> getUserInfo() {
        User user = userService.getCurrentUser();
        if (user == null || user.getId() == null) {
            throw new com.yviang.gobeyond.exception.UnauthorizedException("请先登录");
        }
        User latest = userService.getById(user.getId());
        if (latest == null) {
            throw new com.yviang.gobeyond.exception.UnauthorizedException("用户不存在");
        }
        latest.setPassword(null);
        latest.setToken(null);
        return Result.success(latest);
    }

    /**
     * 更新用户信息（强制绑定服务端会话用户，防止水平越权与敏感字段篡改）
     */
    @PutMapping("/profile")
    public Result<User> updateUserInfo(@RequestBody User user) {
        User currentUser = userService.getCurrentUser();
        if (currentUser == null || currentUser.getId() == null) {
            throw new com.yviang.gobeyond.exception.UnauthorizedException("请先登录");
        }
        if (user == null) {
            throw new com.yviang.gobeyond.exception.BadRequestException("请求体不能为空");
        }
        // 强制覆盖为当前会话用户 ID，完全忽略请求体中的 id 与敏感字段
        user.setId(currentUser.getId());
        User updatedUser = userService.updateUserInfo(user);
        if (updatedUser == null) {
            return Result.error("更新失败");
        }
        updatedUser.setPassword(null);
        updatedUser.setToken(null);
        return Result.success(updatedUser);
    }

    /**
     * 用户登出
     */
    @PostMapping("/logout")
    public Result<String> logout() {
        // JWT是无状态的，客户端删除token即可
        return Result.success("登出成功");
    }

    /**
     * 生成验证码
     */
    @GetMapping("/captcha")
    public Result<String> getCaptcha() {
        try {
            String captchaBase64 = captchaUtil.generateCaptchaBase64();
            return Result.success(captchaBase64);
        } catch (Exception e) {
            return Result.error("生成验证码失败：" + e.getMessage());
        }
    }

    /**
     * 修改密码
     */
    @PutMapping("/password")
    public Result<String> changePassword(@RequestBody Map<String, String> request) {
        try {
            User user = userService.getCurrentUser();
            if (user == null) {
                return Result.error("用户未登录");
            }
            
            String oldPassword = request.get("oldPassword");
            String newPassword = request.get("newPassword");
            
            if (oldPassword == null || newPassword == null) {
                return Result.error("参数不完整");
            }
            
            boolean success = userService.changePassword(user.getId(), oldPassword, newPassword);
            if (success) {
                return Result.success("密码修改成功");
            }
            return Result.error("密码修改失败");
        } catch (Exception e) {
            return Result.error("密码修改失败：" + e.getMessage());
        }
    }

    /**
     * 发送重置密码验证码
     */
    @PostMapping("/forgot-password/send-code")
    public Result<String> sendResetPasswordCode(@RequestBody Map<String, String> request) {
        try {
            String email = request.get("email");
            if (email == null || email.isEmpty()) {
                return Result.error("请输入邮箱地址");
            }
            userService.sendResetPasswordCode(email);
            return Result.success("验证码已发送至您的邮箱");
        } catch (Exception e) {
            return Result.error("发送验证码失败：" + e.getMessage());
        }
    }

    /**
     * 重置密码
     */
    @PostMapping("/forgot-password/reset")
    public Result<String> resetPassword(@RequestBody Map<String, String> request) {
        try {
            String email = request.get("email");
            String code = request.get("code");
            String newPassword = request.get("newPassword");
            
            if (email == null || code == null || newPassword == null) {
                return Result.error("参数不完整");
            }
            
            boolean success = userService.resetPassword(email, code, newPassword);
            if (success) {
                return Result.success("密码重置成功");
            }
            return Result.error("密码重置失败");
        } catch (Exception e) {
            return Result.error("密码重置失败：" + e.getMessage());
        }
    }
}