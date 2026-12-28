package com.yviang.gobeyond.controller;

import com.yviang.gobeyond.common.CaptchaUtil;
import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.dto.LoginRequest;
import com.yviang.gobeyond.dto.LoginResponse;
import com.yviang.gobeyond.dto.RegisterRequest;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.BadRequestException;
import com.yviang.gobeyond.exception.UnauthorizedException;
import com.yviang.gobeyond.exception.WriteRejectedException;
import com.yviang.gobeyond.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 用户认证与账号控制器。
 *
 * <p>所有确定性业务失败统一抛出自定义业务异常，由 {@code GlobalExceptionHandler} 输出与 HTTP 状态码
 * 同值的 {@code Result} 包装（400 参数/验证码错误、401 凭据错误、403 禁用/无权、409 冲突、429 频控）。</p>
 */
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@Validated
public class UserController {

    private final UserService userService;
    private final CaptchaUtil captchaUtil;

    /** 用户登录：强制校验图形验证码；凭据错误返回 401，验证码错误返回 400。 */
    @PostMapping("/login")
    public Result<LoginResponse> login(@RequestBody LoginRequest loginRequest) {
        if (loginRequest == null) {
            throw new BadRequestException("请求体不能为空");
        }
        requireCaptcha(loginRequest.getCaptchaUuid(), loginRequest.getCaptcha());

        LoginResponse loginResponse = userService.login(loginRequest);
        if (loginResponse == null) {
            throw new UnauthorizedException("用户名或密码错误");
        }
        return Result.success(loginResponse);
    }

    /** 用户注册：强制校验图形验证码。 */
    @PostMapping("/register")
    public Result<LoginResponse> register(@RequestBody RegisterRequest registerRequest) {
        if (registerRequest == null) {
            throw new BadRequestException("请求体不能为空");
        }
        requireCaptcha(registerRequest.getCaptchaUuid(), registerRequest.getCaptcha());
        return Result.success(userService.register(registerRequest));
    }

    /** 获取当前登录用户信息。 */
    @GetMapping("/profile")
    public Result<User> getUserInfo() {
        User user = userService.getCurrentUser();
        if (user == null || user.getId() == null) {
            throw new UnauthorizedException("请先登录");
        }
        User latest = userService.getById(user.getId());
        if (latest == null) {
            throw new UnauthorizedException("用户不存在");
        }
        latest.setPassword(null);
        latest.setToken(null);
        return Result.success(latest);
    }

    /** 更新当前登录用户信息（强制绑定服务端会话用户）。 */
    @PutMapping("/profile")
    public Result<User> updateUserInfo(@RequestBody User user) {
        User currentUser = userService.getCurrentUser();
        if (currentUser == null || currentUser.getId() == null) {
            throw new UnauthorizedException("请先登录");
        }
        if (user == null) {
            throw new BadRequestException("请求体不能为空");
        }
        user.setId(currentUser.getId());
        User updatedUser = userService.updateUserInfo(user);
        if (updatedUser == null) {
            throw new WriteRejectedException("更新失败，请重试");
        }
        updatedUser.setPassword(null);
        updatedUser.setToken(null);
        return Result.success(updatedUser);
    }

    /** 用户登出（JWT 无状态，由客户端删除令牌）。 */
    @PostMapping("/logout")
    public Result<String> logout() {
        return Result.success("登出成功");
    }

    /** 生成图形验证码，返回 {@code data:image/png;base64,...|uuid}。 */
    @GetMapping("/captcha")
    public Result<String> getCaptcha() {
        return Result.success(captchaUtil.generateCaptchaBase64());
    }

    /** 修改密码。 */
    @PutMapping("/password")
    public Result<String> changePassword(@RequestBody Map<String, String> request) {
        User user = userService.getCurrentUser();
        if (user == null) {
            throw new UnauthorizedException("请先登录");
        }
        if (request == null) {
            throw new BadRequestException("请求体不能为空");
        }
        String oldPassword = request.get("oldPassword");
        String newPassword = request.get("newPassword");
        if (oldPassword == null || oldPassword.isBlank() || newPassword == null || newPassword.isBlank()) {
            throw new BadRequestException("参数不完整");
        }

        boolean success = userService.changePassword(user.getId(), oldPassword, newPassword);
        if (!success) {
            throw new WriteRejectedException("密码修改失败，请重试");
        }
        return Result.success("密码修改成功");
    }

    /** 发送找回密码验证码（按邮箱/IP 冷却与频控，超限 429）。 */
    @PostMapping("/forgot-password/send-code")
    public Result<String> sendResetPasswordCode(@RequestBody Map<String, String> request,
                                                HttpServletRequest httpRequest) {
        if (request == null) {
            throw new BadRequestException("请求体不能为空");
        }
        String email = request.get("email");
        userService.sendResetPasswordCode(email, clientIp(httpRequest));
        return Result.success("验证码已发送至您的邮箱");
    }

    /** 重置密码（验证码错误次数超限 429）。 */
    @PostMapping("/forgot-password/reset")
    public Result<String> resetPassword(@RequestBody Map<String, String> request,
                                        HttpServletRequest httpRequest) {
        if (request == null) {
            throw new BadRequestException("请求体不能为空");
        }
        String email = request.get("email");
        String code = request.get("code");
        String newPassword = request.get("newPassword");
        if (email == null || email.isBlank() || code == null || code.isBlank()
                || newPassword == null || newPassword.isBlank()) {
            throw new BadRequestException("参数不完整");
        }

        boolean success = userService.resetPassword(email, code, newPassword, clientIp(httpRequest));
        if (!success) {
            throw new WriteRejectedException("密码重置失败，请重试");
        }
        return Result.success("密码重置成功");
    }

    private void requireCaptcha(String uuid, String code) {
        if (uuid == null || uuid.isBlank() || code == null || code.isBlank()) {
            throw new BadRequestException("请输入验证码");
        }
        if (!captchaUtil.verifyCaptcha(uuid, code)) {
            throw new BadRequestException("验证码错误");
        }
    }

    /**
     * 提取客户端 IP：优先取反向代理透传的首个 X-Forwarded-For，部署时需保证仅由可信网关写入该头。
     */
    private String clientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
    }
}
