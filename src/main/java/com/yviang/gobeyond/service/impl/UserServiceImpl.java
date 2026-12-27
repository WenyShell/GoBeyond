package com.yviang.gobeyond.service.impl;

import com.yviang.gobeyond.common.JwtUtil;
import com.yviang.gobeyond.common.PasswordUtil;
import com.yviang.gobeyond.dto.LoginRequest;
import com.yviang.gobeyond.dto.LoginResponse;
import com.yviang.gobeyond.dto.RegisterRequest;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.mapper.UserMapper;
import com.yviang.gobeyond.service.EmailService;
import com.yviang.gobeyond.service.UserService;
import com.yviang.gobeyond.service.VerificationCodeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 用户服务实现类
 */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    /**
     * 头像字段最大长度（字符数）：兼容超长外链 URL 及前端 2MB 以内图片的 Base64 Data URL（约 2.73M 字符）
     */
    private static final int MAX_AVATAR_LENGTH = 4 * 1024 * 1024;
    private static final int MAX_EMAIL_LENGTH = 100;
    private static final int MAX_PHONE_LENGTH = 20;
    private static final int MAX_REAL_NAME_LENGTH = 50;
    private static final int MAX_ID_CARD_LENGTH = 18;

    private final UserMapper userMapper;
    private final EmailService emailService;
    private final VerificationCodeService verificationCodeService;

    @Override
    public LoginResponse login(LoginRequest loginRequest) {
        // 查找用户
        User user = userMapper.selectByUsername(loginRequest.getUsername());
        if (user == null) {
            return null;
        }
        
        // 验证密码
        if (!PasswordUtil.matches(loginRequest.getPassword(), user.getPassword())) {
            return null;
        }
        
        // 检查用户状态
        if (user.getStatus() != 1) {
            return null;
        }
        
        // 生成token
        String token = JwtUtil.generateToken(user.getId(), user.getUsername());
        
        // 更新最后登录时间
        user.setLastLoginTime(LocalDateTime.now());
        userMapper.update(user);
        
        // 返回登录响应（不包含密码等敏感信息）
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

    @Override
    public LoginResponse register(RegisterRequest registerRequest) {
        // 验证密码确认
        if (!registerRequest.getPassword().equals(registerRequest.getConfirmPassword())) {
            throw new RuntimeException("两次输入的密码不一致");
        }

        // 归一化注册唯一字段，避免空白字符串写入唯一索引列
        String username = normalizeBlankToNull(registerRequest.getUsername());
        if (username == null) {
            throw new RuntimeException("用户名不能为空");
        }

        String email = normalizeBlankToNull(registerRequest.getEmail());
        if (email == null) {
            throw new RuntimeException("邮箱不能为空");
        }

        String phone = normalizeBlankToNull(registerRequest.getPhone());

        // 检查用户名是否已存在
        User existingUser = userMapper.selectByUsername(username);
        if (existingUser != null) {
            throw new RuntimeException("用户名已存在");
        }

        // 检查邮箱是否已存在
        User existingEmailUser = userMapper.selectByEmail(email);
        if (existingEmailUser != null) {
            throw new RuntimeException("邮箱已被注册");
        }

        // 检查手机号是否已存在
        if (phone != null) {
            User existingPhoneUser = userMapper.selectByPhone(phone);
            if (existingPhoneUser != null) {
                throw new RuntimeException("手机号已被注册");
            }
        }

        // 创建用户
        User user = new User();
        user.setUsername(username);
        user.setPassword(PasswordUtil.encode(registerRequest.getPassword())); // 加密密码
        user.setEmail(email);
        user.setPhone(phone);
        user.setRealName(registerRequest.getRealName());
        user.setGender(registerRequest.getGender());
        user.setBirthday(registerRequest.getBirthday());
        user.setRole(0); // 默认普通用户
        user.setStatus(1); // 启用状态
        user.setCreateTime(LocalDateTime.now());
        
        // 保存到数据库
        int result = userMapper.insert(user);
        if (result > 0) {
            // 生成token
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
        
        throw new RuntimeException("注册失败，请稍后重试");
    }

    private String normalizeBlankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @Override
    public User getById(Long id) {
        return userMapper.selectById(id);
    }

    @Override
    public User getCurrentUser() {
        return com.yviang.gobeyond.interceptor.UserContext.get();
    }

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

    @Override
    public boolean changePassword(Long userId, String oldPassword, String newPassword) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new RuntimeException("用户不存在");
        }
        
        if (!PasswordUtil.matches(oldPassword, user.getPassword())) {
            throw new RuntimeException("原密码错误");
        }
        
        User updateUser = new User();
        updateUser.setId(userId);
        updateUser.setPassword(PasswordUtil.encode(newPassword));
        updateUser.setUpdateTime(LocalDateTime.now());
        
        return userMapper.update(updateUser) > 0;
    }

    @Override
    public void sendResetPasswordCode(String email) {
        User user = userMapper.selectByEmail(email);
        if (user == null) {
            throw new RuntimeException("该邮箱未注册");
        }
        
        String code = verificationCodeService.generateCodeForEmail(email);
        emailService.sendVerificationCode(email, code);
    }

    @Override
    public boolean resetPassword(String email, String code, String newPassword) {
        if (!verificationCodeService.verifyCode(email, code)) {
            throw new RuntimeException("验证码错误或已过期");
        }
        
        User user = userMapper.selectByEmail(email);
        if (user == null) {
            throw new RuntimeException("用户不存在");
        }
        
        User updateUser = new User();
        updateUser.setId(user.getId());
        updateUser.setPassword(PasswordUtil.encode(newPassword));
        updateUser.setUpdateTime(LocalDateTime.now());
        
        boolean success = userMapper.update(updateUser) > 0;
        
        if (success) {
            emailService.sendPasswordResetSuccess(email);
        }
        
        return success;
    }
}