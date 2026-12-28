package com.yviang.gobeyond;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.common.CaptchaCode;
import com.yviang.gobeyond.common.CaptchaUtil;
import com.yviang.gobeyond.common.PasswordUtil;
import com.yviang.gobeyond.common.SecurityRateLimiter;
import com.yviang.gobeyond.controller.UserController;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.GlobalExceptionHandler;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.mapper.UserMapper;
import com.yviang.gobeyond.service.EmailService;
import com.yviang.gobeyond.service.VerificationCodeService;
import com.yviang.gobeyond.service.impl.UserServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 登录验证码必验、HTTP 错误码收口、找回密码频控/重置保护与邮件 From 一致性回归测试。
 */
@ExtendWith(MockitoExtension.class)
class AccountSecurityUnitTest {

    private static final String MAIL_FROM = "noreply@gobeyond.local";

    @Mock
    private UserMapper userMapper;
    @Mock
    private JavaMailSender mailSender;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MutableClock clock;
    private CaptchaUtil captchaUtil;
    private VerificationCodeService verificationCodeService;
    private SecurityRateLimiter rateLimiter;
    private EmailService emailService;
    private MockMvc mockMvc;

    private static final class MutableClock extends Clock {
        private Instant current = Instant.parse("2026-01-01T00:00:00Z");
        private final ZoneId zone = ZoneOffset.UTC;

        void advance(Duration duration) {
            current = current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        captchaUtil = new CaptchaUtil(20, clock);
        verificationCodeService = new VerificationCodeService(20, 3, clock);
        rateLimiter = new SecurityRateLimiter(100, clock);
        emailService = new EmailService(mailSender, MAIL_FROM);
        UserServiceImpl userService = new UserServiceImpl(
                userMapper, emailService, verificationCodeService, rateLimiter,
                60, 2, 3, 3);
        mockMvc = MockMvcBuilders.standaloneSetup(new UserController(userService, captchaUtil))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private String[] freshCaptcha() {
        CaptchaCode captchaCode = captchaUtil.generateCaptcha();
        return new String[]{captchaCode.getCode(), captchaCode.getUuid()};
    }

    private String loginJson(String username, String password, String captcha, String uuid) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", username);
        body.put("password", password);
        if (captcha != null) {
            body.put("captcha", captcha);
        }
        if (uuid != null) {
            body.put("captchaUuid", uuid);
        }
        return objectMapper.writeValueAsString(body);
    }

    private User activeUser(String username, String rawPassword) {
        User user = new User();
        user.setId(1L);
        user.setUsername(username);
        user.setPassword(PasswordUtil.encode(rawPassword));
        user.setEmail(username + "@example.com");
        user.setStatus(1);
        user.setRole(0);
        return user;
    }

    @Test
    void login_missingOrWrongCaptcha_isAlwaysRejectedWith400_andDoesNotHitUserStore() throws Exception {
        mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("alice", "secret123", null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("请输入验证码"));

        String[] captcha = freshCaptcha();
        mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("alice", "secret123", null, captcha[1])))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("alice", "secret123", captcha[0], null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        String[] wrongCaptcha = freshCaptcha();
        mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("alice", "secret123", "ZZZZ", wrongCaptcha[1])))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("验证码错误"));

        verify(userMapper, never()).selectByUsername(anyString());
    }

    @Test
    void login_invalidCredentials_returns401UniformMessage_andValidCaptchaSucceedsOnce() throws Exception {
        User alice = activeUser("alice", "secret123");
        when(userMapper.selectByUsername("alice")).thenReturn(alice);
        when(userMapper.update(any(User.class))).thenReturn(1);

        // 密码错误 -> 401，统一安全文案，不泄露 password 或内部异常
        String[] captcha1 = freshCaptcha();
        String body1 = mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("alice", "wrongpass", captcha1[0], captcha1[1])))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("用户名或密码错误"))
                .andReturn().getResponse().getContentAsString();
        assertFalse(body1.contains("Exception"));
        assertFalse(body1.contains("password"));

        // 同一验证码不可重放（即便凭据正确）-> 400
        mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("alice", "secret123", captcha1[0], captcha1[1])))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 新验证码 + 正确凭据 -> 200 并签发 token
        String[] captcha2 = freshCaptcha();
        mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("alice", "secret123", captcha2[0], captcha2[1])))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.password").doesNotExist());

        // 未知用户名同样返回 401 统一文案（防账号枚举）
        String[] captcha3 = freshCaptcha();
        mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("nobody", "secret123", captcha3[0], captcha3[1])))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));

        // 被禁用账号同样返回统一 401 文案
        User disabled = activeUser("disabled", "secret123");
        disabled.setId(2L);
        disabled.setStatus(0);
        when(userMapper.selectByUsername("disabled")).thenReturn(disabled);
        String[] captcha4 = freshCaptcha();
        mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("disabled", "secret123", captcha4[0], captcha4[1])))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));
    }

    @Test
    void changePassword_wrongOldPassword_returns401() throws Exception {
        User alice = activeUser("alice", "secret123");
        UserContext.set(alice);
        when(userMapper.selectById(1L)).thenReturn(alice);

        mockMvc.perform(put("/api/users/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"bad-old\",\"newPassword\":\"newpass123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("原密码错误"));
    }

    @Test
    void register_duplicateUsername_returns409WithRejectedOutcome() throws Exception {
        when(userMapper.selectByUsername("alice")).thenReturn(activeUser("alice", "secret123"));
        String[] captcha = freshCaptcha();
        String payload = """
                {
                  "username": "alice",
                  "password": "secret123",
                  "confirmPassword": "secret123",
                  "email": "new@example.com",
                  "captcha": "%s",
                  "captchaUuid": "%s"
                }
                """.formatted(captcha[0], captcha[1]);

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.data.outcome").value("rejected"));
    }

    @Test
    void unknownServerError_returns500SafeMessageWithoutLeakingInternals() throws Exception {
        when(userMapper.selectByUsername(anyString()))
                .thenThrow(new RuntimeException("SQLException: jdbc:mysql://secret-host/db password=leak"));
        String[] captcha = freshCaptcha();

        String body = mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("alice", "secret123", captcha[0], captcha[1])))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("系统繁忙，请稍后重试"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertFalse(body.contains("jdbc"));
        assertFalse(body.contains("secret-host"));
        assertFalse(body.contains("RuntimeException"));
        assertFalse(body.contains("password"));
    }

    @Test
    void forgotPasswordSendCode_enforcesPerEmailCooldownAndPerIpLimit_with429() throws Exception {
        User alice = activeUser("alice", "secret123");
        when(userMapper.selectByEmail("alice@example.com")).thenReturn(alice);
        // bob@example.com 请求会被 IP 维度频控在查库前直接拒绝（429），无需 stub 邮箱查询

        // 首次发送成功，且邮件 From 严格等于配置的 spring.mail.username
        mockMvc.perform(post("/api/users/forgot-password/send-code")
                        .header("X-Forwarded-For", "10.0.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, times(1)).send(messageCaptor.capture());
        SimpleMailMessage sent = messageCaptor.getValue();
        assertEquals(MAIL_FROM, sent.getFrom(), "邮件 From 必须与 spring.mail.username 一致");
        assertArrayEquals(new String[]{"alice@example.com"}, sent.getTo());

        // 同邮箱同 IP 冷却期内重复发送 -> 429
        mockMvc.perform(post("/api/users/forgot-password/send-code")
                        .header("X-Forwarded-For", "10.0.0.2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@example.com\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(429));

        // 不同邮箱但同 IP 冷却期内发送 -> IP 维度 429
        mockMvc.perform(post("/api/users/forgot-password/send-code")
                        .header("X-Forwarded-For", "10.0.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bob@example.com\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(429));

        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
    }

    @Test
    void forgotPasswordSendCode_unregisteredEmailReturns200WithoutSendingMail() throws Exception {
        when(userMapper.selectByEmail("ghost@example.com")).thenReturn(null);

        mockMvc.perform(post("/api/users/forgot-password/send-code")
                        .header("X-Forwarded-For", "10.0.0.3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ghost@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(mailSender, never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void forgotPasswordReset_wrongCodeAttemptsExceeded_returns429_andInvalidatesCode() throws Exception {
        // 错误验证码在查用户前即被拒绝，无需 stub selectByEmail
        String issuedCode = verificationCodeService.generateCodeForEmail("alice@example.com");
        String wrongCode = "000000".equals(issuedCode) ? "111111" : "000000";

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/users/forgot-password/reset")
                            .header("X-Forwarded-For", "10.0.0.4")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"alice@example.com\",\"code\":\"" + wrongCode + "\",\"newPassword\":\"newpass123\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        }

        mockMvc.perform(post("/api/users/forgot-password/reset")
                        .header("X-Forwarded-For", "10.0.0.4")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@example.com\",\"code\":\"" + wrongCode + "\",\"newPassword\":\"newpass123\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(429));

        verify(userMapper, never()).update(any(User.class));
        assertTrue(verificationCodeService.isCodeExpired("alice@example.com"),
                "超限后必须失效当前验证码");
    }

    @Test
    void forgotPasswordReset_validCode_resetsOnceAndSendsMailWithConfiguredFrom() throws Exception {
        User alice = activeUser("alice", "secret123");
        when(userMapper.selectByEmail("alice@example.com")).thenReturn(alice);
        when(userMapper.update(any(User.class))).thenReturn(1);
        String code = verificationCodeService.generateCodeForEmail("alice@example.com");

        mockMvc.perform(post("/api/users/forgot-password/reset")
                        .header("X-Forwarded-For", "10.0.0.5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@example.com\",\"code\":\"" + code + "\",\"newPassword\":\"newpass123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userMapper, times(1)).update(userCaptor.capture());
        assertNotEquals("newpass123", userCaptor.getValue().getPassword(), "新密码必须哈希存储");
        assertTrue(PasswordUtil.matches("newpass123", userCaptor.getValue().getPassword()));

        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, times(1)).send(messageCaptor.capture());
        assertEquals(MAIL_FROM, messageCaptor.getValue().getFrom());

        // 同一验证码二次使用必须失败（一次性消费）
        mockMvc.perform(post("/api/users/forgot-password/reset")
                        .header("X-Forwarded-For", "10.0.0.5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@example.com\",\"code\":\"" + code + "\",\"newPassword\":\"otherpass123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }
}
