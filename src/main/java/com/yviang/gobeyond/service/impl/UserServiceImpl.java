package com.yviang.gobeyond.service.impl;

import com.yviang.gobeyond.common.JwtUtil;
import com.yviang.gobeyond.common.PasswordUtil;
import com.yviang.gobeyond.common.SecurityRateLimiter;
import com.yviang.gobeyond.dto.LoginRequest;
import com.yviang.gobeyond.dto.LoginResponse;
import com.yviang.gobeyond.dto.RegisterRequest;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.BadRequestException;
import com.yviang.gobeyond.exception.ConflictException;
import com.yviang.gobeyond.exception.NotFoundException;
import com.yviang.gobeyond.exception.TooManyRequestsException;
import com.yviang.gobeyond.exception.UnauthorizedException;
import com.yviang.gobeyond.exception.WriteRejectedException;
import com.yviang.gobeyond.mapper.UserMapper;
import com.yviang.gobeyond.service.EmailService;
import com.yviang.gobeyond.service.UserService;
import com.yviang.gobeyond.service.VerificationCodeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 用户账号与认证领域服务实现类。
 *
 * <p><b>安全约束</b>：</p>
 * <ul>
 *   <li>密码统一通过 {@link PasswordUtil} 哈希存储与校验，接口响应绝不回传密文密码；</li>
 *   <li>个人资料更新严格以 {@code UserContext} 绑定用户为目标，且仅允许修改白名单资料字段，
 *       彻底免疫 IDOR 越权与 {@code role/status/password} 等敏感字段篡改；</li>
 *   <li>空白字符串在入库前统一归一化为 {@code null}，避免唯一索引列或 JSON 列被空白值污染。</li>
 * </ul>
 */
@Service
public class UserServiceImpl implements UserService {

    /**
     * 头像字段最大长度（字符数）：兼容超长外链 URL 及前端 2MB 以内图片的 Base64 Data URL（约 2.73M 字符）
     */
    private static final int MAX_AVATAR_LENGTH = 4 * 1024 * 1024;
    private static final int MAX_EMAIL_LENGTH = 100;
    private static final int MAX_PHONE_LENGTH = 20;
    private static final int MAX_REAL_NAME_LENGTH = 50;
    private static final int MAX_ID_CARD_LENGTH = 18;
    private static final Duration SEND_WINDOW = Duration.ofHours(1);
    private static final Duration RESET_WINDOW = Duration.ofMinutes(15);

    private final UserMapper userMapper;
    private final EmailService emailService;
    private final VerificationCodeService verificationCodeService;
    private final SecurityRateLimiter rateLimiter;
    private final Duration sendCooldown;
    private final int sendMaxPerHour;
    private final int ipMaxPerHour;
    private final int resetMaxWrongAttempts;

    @Autowired
    public UserServiceImpl(
            UserMapper userMapper,
            EmailService emailService,
            VerificationCodeService verificationCodeService,
            SecurityRateLimiter rateLimiter,
            @Value("${gobeyond.security.forgot-password.send-cooldown-seconds:60}") long sendCooldownSeconds,
            @Value("${gobeyond.security.forgot-password.send-max-per-hour:5}") int sendMaxPerHour,
            @Value("${gobeyond.security.forgot-password.ip-max-per-hour:20}") int ipMaxPerHour,
            @Value("${gobeyond.security.forgot-password.reset-max-wrong-attempts:5}") int resetMaxWrongAttempts) {
        this.userMapper = userMapper;
        this.emailService = emailService;
        this.verificationCodeService = verificationCodeService;
        this.rateLimiter = rateLimiter;
        this.sendCooldown = Duration.ofSeconds(sendCooldownSeconds);
        this.sendMaxPerHour = sendMaxPerHour;
        this.ipMaxPerHour = ipMaxPerHour;
        this.resetMaxWrongAttempts = resetMaxWrongAttempts;
    }

    /** 兼容既有单元测试的三参构造器，使用本地默认频控阈值。 */
    public UserServiceImpl(UserMapper userMapper,
                           EmailService emailService,
                           VerificationCodeService verificationCodeService) {
        this(userMapper, emailService, verificationCodeService, new SecurityRateLimiter(1000),
                60, 5, 20, 5);
    }

    /**
     * 校验用户名密码与账号启用状态，签发 JWT 并刷新最后登录时间。
     *
     * @param loginRequest 登录请求参数
     * @return 登录成功返回含 JWT 的脱敏用户信息；账号不存在、密码不匹配或被禁用时返回 {@code null}
     */
    @Override
    public LoginResponse login(LoginRequest loginRequest) {
        User user = userMapper.selectByUsername(loginRequest.getUsername());
        if (user == null) {
            return null;
        }
        if (!PasswordUtil.matches(loginRequest.getPassword(), user.getPassword())) {
            return null;
        }
        if (user.getStatus() != 1) {
            return null;
        }

        String token = JwtUtil.generateToken(user.getId(), user.getUsername());
        user.setLastLoginTime(LocalDateTime.now());
        userMapper.update(user);

        // 返回脱敏后的登录响应（绝不包含 password 字段）
        return new LoginResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getPhone(),
                user.getAvatar(),
                user.getRealName(),
                user.getRole(),
                token
        );
    }

    /**
     * 注册普通用户账号（强制 {@code role=0, status=1}），校验用户名/邮箱/手机号唯一性并签发 JWT。
     *
     * @param registerRequest 注册请求参数
     * @return 注册成功后的登录态响应
     * @throws RuntimeException 密码不一致、必填项缺失、唯一字段冲突或落库失败时抛出
     */
    @Override
    public LoginResponse register(RegisterRequest registerRequest) {
        if (!registerRequest.getPassword().equals(registerRequest.getConfirmPassword())) {
            throw new BadRequestException("两次输入的密码不一致");
        }

        // 归一化注册唯一字段，避免空白字符串写入唯一索引列导致误冲突
        String username = normalizeBlankToNull(registerRequest.getUsername());
        if (username == null) {
            throw new BadRequestException("用户名不能为空");
        }

        String email = normalizeBlankToNull(registerRequest.getEmail());
        if (email == null) {
            throw new BadRequestException("邮箱不能为空");
        }

        String phone = normalizeBlankToNull(registerRequest.getPhone());

        if (userMapper.selectByUsername(username) != null) {
            throw new ConflictException("用户名已存在");
        }
        if (userMapper.selectByEmail(email) != null) {
            throw new ConflictException("邮箱已被注册");
        }
        if (phone != null && userMapper.selectByPhone(phone) != null) {
            throw new ConflictException("手机号已被注册");
        }

        User user = new User();
        user.setUsername(username);
        user.setPassword(PasswordUtil.encode(registerRequest.getPassword()));
        user.setEmail(email);
        user.setPhone(phone);
        user.setRealName(registerRequest.getRealName());
        user.setGender(registerRequest.getGender());
        user.setBirthday(registerRequest.getBirthday());
        user.setRole(0);
        user.setStatus(1);
        user.setCreateTime(LocalDateTime.now());

        int result = userMapper.insert(user);
        if (result > 0) {
            String token = JwtUtil.generateToken(user.getId(), user.getUsername());
            return new LoginResponse(
                    user.getId(),
                    user.getUsername(),
                    user.getEmail(),
                    user.getPhone(),
                    user.getAvatar(),
                    user.getRealName(),
                    user.getRole(),
                    token
            );
        }

        throw new WriteRejectedException("注册失败，请稍后重试");
    }

    /**
     * 将空白字符串归一化为 {@code null}，防止空串污染唯一索引列或 JSON 字段。
     */
    private String normalizeBlankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 按主键查询未删除用户。
     *
     * @param id 用户ID
     * @return 用户实体，不存在返回 {@code null}
     */
    @Override
    public User getById(Long id) {
        return userMapper.selectById(id);
    }

    /**
     * 获取当前请求线程绑定的已认证用户。
     *
     * @return 当前用户，未认证时返回 {@code null}
     */
    @Override
    public User getCurrentUser() {
        return com.yviang.gobeyond.interceptor.UserContext.get();
    }

    /**
     * 更新当前登录用户的个人资料（仅支持白名单字段，防 IDOR 与敏感字段篡改）。
     *
     * @param user 待更新字段载体（仅提取 email/phone/realName/idCard/gender/birthday/avatar/preferences）
     * @return 更新后的最新用户资料
     * @throws com.yviang.gobeyond.exception.UnauthorizedException 未登录时抛出
     * @throws com.yviang.gobeyond.exception.BadRequestException   字段超长时抛出
     * @throws com.yviang.gobeyond.exception.ConflictException     邮箱或手机号被他人占用时抛出
     */
    @Override
    public User updateUserInfo(User user) {
        User currentUser = getCurrentUser();
        if (currentUser == null || currentUser.getId() == null) {
            throw new com.yviang.gobeyond.exception.UnauthorizedException("请先登录");
        }
        Long targetUserId = currentUser.getId();

        // 仅允许更新白名单个人资料字段，完全忽略请求体中的 id/role/status/password/username 等敏感字段
        User updateUser = new User();
        updateUser.setId(targetUserId);

        if (user != null) {
            String email = normalizeBlankToNull(user.getEmail());
            if (email != null) {
                if (email.length() > MAX_EMAIL_LENGTH) {
                    throw new com.yviang.gobeyond.exception.BadRequestException("邮箱长度不能超过 100 个字符");
                }
                User emailOwner = userMapper.selectByEmail(email);
                if (emailOwner != null && !targetUserId.equals(emailOwner.getId())) {
                    throw new com.yviang.gobeyond.exception.ConflictException("邮箱已被其他用户使用");
                }
                updateUser.setEmail(email);
            }

            String phone = normalizeBlankToNull(user.getPhone());
            if (phone != null) {
                if (phone.length() > MAX_PHONE_LENGTH) {
                    throw new com.yviang.gobeyond.exception.BadRequestException("手机号长度不能超过 20 个字符");
                }
                User phoneOwner = userMapper.selectByPhone(phone);
                if (phoneOwner != null && !targetUserId.equals(phoneOwner.getId())) {
                    throw new com.yviang.gobeyond.exception.ConflictException("手机号已被其他用户使用");
                }
                updateUser.setPhone(phone);
            }

            String realName = normalizeBlankToNull(user.getRealName());
            if (realName != null && realName.length() > MAX_REAL_NAME_LENGTH) {
                throw new com.yviang.gobeyond.exception.BadRequestException("昵称或姓名长度不能超过 50 个字符");
            }
            updateUser.setRealName(realName);

            String idCard = normalizeBlankToNull(user.getIdCard());
            if (idCard != null && idCard.length() > MAX_ID_CARD_LENGTH) {
                throw new com.yviang.gobeyond.exception.BadRequestException("身份证号长度不能超过 18 个字符");
            }
            updateUser.setIdCard(idCard);

            updateUser.setGender(user.getGender());
            updateUser.setBirthday(user.getBirthday());

            String avatar = normalizeBlankToNull(user.getAvatar());
            if (avatar != null && avatar.length() > MAX_AVATAR_LENGTH) {
                throw new com.yviang.gobeyond.exception.BadRequestException("头像地址或图片数据过长，请上传不超过 2MB 的图片");
            }
            updateUser.setAvatar(avatar);

            updateUser.setPreferences(normalizeBlankToNull(user.getPreferences()));
        }
        updateUser.setUpdateTime(LocalDateTime.now());

        // 若没有提供任何可更新字段，直接返回最新资料，避免 MyBatis 动态 SET 为空报错
        if (updateUser.getEmail() == null
                && updateUser.getPhone() == null
                && updateUser.getRealName() == null
                && updateUser.getIdCard() == null
                && updateUser.getGender() == null
                && updateUser.getBirthday() == null
                && updateUser.getAvatar() == null
                && updateUser.getPreferences() == null) {
            return userMapper.selectById(targetUserId);
        }

        int result = userMapper.update(updateUser);
        if (result > 0) {
            return userMapper.selectById(targetUserId);
        }
        return null;
    }

    /**
     * 校验原密码后修改当前登录用户密码。
     *
     * @param userId      用户ID
     * @param oldPassword 原明文密码
     * @param newPassword 新明文密码
     * @return 更新成功返回 {@code true}
     * @throws RuntimeException 用户不存在或原密码不匹配时抛出
     */
    @Override
    public boolean changePassword(Long userId, String oldPassword, String newPassword) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new NotFoundException("用户不存在");
        }
        if (!PasswordUtil.matches(oldPassword, user.getPassword())) {
            throw new UnauthorizedException("原密码错误");
        }

        User updateUser = new User();
        updateUser.setId(userId);
        updateUser.setPassword(PasswordUtil.encode(newPassword));
        updateUser.setUpdateTime(LocalDateTime.now());

        return userMapper.update(updateUser) > 0;
    }

    /** 向已注册邮箱签发并发送 6 位找回密码验证码（无客户端 IP 时降级为本地默认键）。 */
    @Override
    public void sendResetPasswordCode(String email) {
        sendResetPasswordCode(email, "unknown");
    }

    /**
     * 按邮箱与客户端 IP 双重频控签发找回密码验证码；未注册邮箱同样消耗配额并返回成功，避免账号枚举。
     *
     * @throws TooManyRequestsException 触发冷却间隔或单位时间上限时抛出（HTTP 429）
     */
    @Override
    public void sendResetPasswordCode(String email, String clientIp) {
        String normalizedEmail = normalizeBlankToNull(email);
        if (normalizedEmail == null) {
            throw new BadRequestException("请输入邮箱地址");
        }
        String ipKey = normalizeBlankToNull(clientIp) == null ? "unknown" : clientIp.trim();
        if (!rateLimiter.tryAcquire("send:email:" + normalizedEmail, sendCooldown, sendMaxPerHour, SEND_WINDOW)) {
            throw new TooManyRequestsException("发送过于频繁，请稍后再试");
        }
        if (!rateLimiter.tryAcquire("send:ip:" + ipKey, sendCooldown, ipMaxPerHour, SEND_WINDOW)) {
            throw new TooManyRequestsException("请求过于频繁，请稍后再试");
        }

        User user = userMapper.selectByEmail(normalizedEmail);
        if (user == null) {
            return;
        }
        String code = verificationCodeService.generateCodeForEmail(normalizedEmail);
        emailService.sendVerificationCode(normalizedEmail, code);
    }

    @Override
    public boolean resetPassword(String email, String code, String newPassword) {
        return resetPassword(email, code, newPassword, "unknown");
    }

    /**
     * 核验一次性验证码并重置密码；错误尝试超限返回 429 并失效当前验证码。
     */
    @Override
    public boolean resetPassword(String email, String code, String newPassword, String clientIp) {
        String normalizedEmail = normalizeBlankToNull(email);
        if (normalizedEmail == null || code == null || newPassword == null || newPassword.isBlank()) {
            throw new BadRequestException("参数不完整");
        }
        String failKey = "reset:fail:" + normalizedEmail;
        if (!rateLimiter.tryAcquire(failKey, Duration.ZERO, resetMaxWrongAttempts, RESET_WINDOW)) {
            verificationCodeService.removeCode(normalizedEmail);
            throw new TooManyRequestsException("验证码错误次数过多，请稍后重新获取");
        }

        if (!verificationCodeService.verifyCode(normalizedEmail, code)) {
            throw new BadRequestException("验证码错误或已过期");
        }

        User user = userMapper.selectByEmail(normalizedEmail);
        if (user == null) {
            throw new NotFoundException("用户不存在");
        }

        User updateUser = new User();
        updateUser.setId(user.getId());
        updateUser.setPassword(PasswordUtil.encode(newPassword));
        updateUser.setUpdateTime(LocalDateTime.now());

        boolean success = userMapper.update(updateUser) > 0;
        if (success) {
            rateLimiter.reset(failKey);
            emailService.sendPasswordResetSuccess(normalizedEmail);
        }
        return success;
    }
}
