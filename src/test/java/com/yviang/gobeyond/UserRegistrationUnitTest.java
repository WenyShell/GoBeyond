package com.yviang.gobeyond;

import com.yviang.gobeyond.common.CaptchaUtil;
import com.yviang.gobeyond.controller.UserController;
import com.yviang.gobeyond.dto.LoginResponse;
import com.yviang.gobeyond.dto.RegisterRequest;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.GlobalExceptionHandler;
import com.yviang.gobeyond.mapper.UserMapper;
import com.yviang.gobeyond.service.EmailService;
import com.yviang.gobeyond.service.VerificationCodeService;
import com.yviang.gobeyond.service.impl.UserServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class UserRegistrationUnitTest {

    @Mock
    private UserMapper userMapper;

    @Mock
    private EmailService emailService;

    @Mock
    private VerificationCodeService verificationCodeService;

    @Mock
    private CaptchaUtil captchaUtil;

    private UserServiceImpl userService;
    private MockMvc mockMvc;
    private List<User> storedUsers;
    private AtomicLong idGenerator;

    @BeforeEach
    void setUp() {
        userService = new UserServiceImpl(userMapper, emailService, verificationCodeService);
        UserController controller = new UserController(userService, captchaUtil);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        storedUsers = new ArrayList<>();
        idGenerator = new AtomicLong(1L);

        lenient().when(userMapper.selectByUsername(anyString())).thenAnswer(invocation -> {
            String username = invocation.getArgument(0);
            return storedUsers.stream()
                    .filter(u -> Objects.equals(u.getUsername(), username))
                    .findFirst()
                    .orElse(null);
        });

        lenient().when(userMapper.selectByEmail(anyString())).thenAnswer(invocation -> {
            String email = invocation.getArgument(0);
            return storedUsers.stream()
                    .filter(u -> Objects.equals(u.getEmail(), email))
                    .findFirst()
                    .orElse(null);
        });

        lenient().when(userMapper.selectByPhone(anyString())).thenAnswer(invocation -> {
            String phone = invocation.getArgument(0);
            return storedUsers.stream()
                    .filter(u -> Objects.equals(u.getPhone(), phone))
                    .findFirst()
                    .orElse(null);
        });

        lenient().when(userMapper.insert(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            if (user.getUsername() == null || user.getEmail() == null) {
                throw new DataIntegrityViolationException("NOT NULL constraint failed");
            }
            // 模拟 MySQL UNIQUE 索引行为：非 NULL 值不可重复，多个 NULL 允许共存
            for (User existing : storedUsers) {
                if (Objects.equals(existing.getUsername(), user.getUsername())) {
                    throw new DuplicateKeyException("uk_username");
                }
                if (Objects.equals(existing.getEmail(), user.getEmail())) {
                    throw new DuplicateKeyException("uk_email");
                }
                if (user.getPhone() != null && Objects.equals(existing.getPhone(), user.getPhone())) {
                    throw new DuplicateKeyException("uk_phone");
                }
            }
            user.setId(idGenerator.getAndIncrement());
            storedUsers.add(user);
            return 1;
        });
    }

    private RegisterRequest buildRequest(String username, String email, String phone) {
        RegisterRequest req = new RegisterRequest();
        req.setUsername(username);
        req.setPassword("secret123");
        req.setConfirmPassword("secret123");
        req.setEmail(email);
        req.setPhone(phone);
        return req;
    }

    @Test
    void consecutiveUsersWithEmptyBlankAndNullPhone_allSucceedAndPersistNull() {
        LoginResponse r1 = userService.register(buildRequest("user_empty_1", "empty1@example.com", ""));
        LoginResponse r2 = userService.register(buildRequest("user_empty_2", "empty2@example.com", ""));
        LoginResponse r3 = userService.register(buildRequest("user_blank_1", "blank1@example.com", "   "));
        LoginResponse r4 = userService.register(buildRequest("user_blank_2", "blank2@example.com", " \t\n "));
        LoginResponse r5 = userService.register(buildRequest("user_null_1", "null1@example.com", null));
        LoginResponse r6 = userService.register(buildRequest("user_null_2", "null2@example.com", null));

        for (LoginResponse response : List.of(r1, r2, r3, r4, r5, r6)) {
            assertNotNull(response.getId());
            assertNull(response.getPhone());
        }

        assertEquals(6, storedUsers.size());
        assertTrue(storedUsers.stream().allMatch(u -> u.getPhone() == null));
        verify(userMapper, never()).selectByPhone(any());
    }

    @Test
    void duplicateNonEmptyPhone_isStillRejected() {
        LoginResponse r1 = userService.register(buildRequest("phone_user_1", "p1@example.com", " 13800138000 "));
        assertEquals("13800138000", r1.getPhone());
        assertEquals("13800138000", storedUsers.get(0).getPhone());

        RuntimeException exExact = assertThrows(RuntimeException.class, () ->
                userService.register(buildRequest("phone_user_2", "p2@example.com", "13800138000")));
        assertEquals("手机号已被注册", exExact.getMessage());

        RuntimeException exPadded = assertThrows(RuntimeException.class, () ->
                userService.register(buildRequest("phone_user_3", "p3@example.com", "  13800138000  ")));
        assertEquals("手机号已被注册", exPadded.getMessage());

        assertEquals(1, storedUsers.size());
    }

    @Test
    void blankRequiredUniqueFields_areRejectedBeforeInsert() {
        RuntimeException blankEmail = assertThrows(RuntimeException.class, () ->
                userService.register(buildRequest("user_a", "   ", "")));
        assertEquals("邮箱不能为空", blankEmail.getMessage());

        RuntimeException emptyEmail = assertThrows(RuntimeException.class, () ->
                userService.register(buildRequest("user_b", "", null)));
        assertEquals("邮箱不能为空", emptyEmail.getMessage());

        RuntimeException nullEmail = assertThrows(RuntimeException.class, () ->
                userService.register(buildRequest("user_c", null, null)));
        assertEquals("邮箱不能为空", nullEmail.getMessage());

        RuntimeException blankUsername = assertThrows(RuntimeException.class, () ->
                userService.register(buildRequest("   ", "valid@example.com", null)));
        assertEquals("用户名不能为空", blankUsername.getMessage());

        verify(userMapper, never()).insert(any());

        LoginResponse created = userService.register(buildRequest("  alice  ", "  alice@example.com  ", "  "));
        assertEquals("alice", created.getUsername());
        assertEquals("alice@example.com", created.getEmail());
        assertNull(created.getPhone());

        RuntimeException dupEmail = assertThrows(RuntimeException.class, () ->
                userService.register(buildRequest("bob", "alice@example.com", null)));
        assertEquals("邮箱已被注册", dupEmail.getMessage());

        RuntimeException dupUsername = assertThrows(RuntimeException.class, () ->
                userService.register(buildRequest("alice", "bob@example.com", null)));
        assertEquals("用户名已存在", dupUsername.getMessage());
    }

    @Test
    void controllerRegisterEndpoint_handlesBlankPhonesAndDuplicatePhone() throws Exception {
        when(captchaUtil.verifyCaptcha(anyString(), anyString())).thenReturn(true);

        String user1Payload = """
                {
                  "username": "http_u1",
                  "password": "secret123",
                  "confirmPassword": "secret123",
                  "email": "http_u1@example.com",
                  "phone": "",
                  "captcha": "ABCD",
                  "captchaUuid": "uuid-1"
                }
                """;
        String user2Payload = """
                {
                  "username": "http_u2",
                  "password": "secret123",
                  "confirmPassword": "secret123",
                  "email": "http_u2@example.com",
                  "phone": "   ",
                  "captcha": "ABCD",
                  "captchaUuid": "uuid-2"
                }
                """;
        String user3Payload = """
                {
                  "username": "http_u3",
                  "password": "secret123",
                  "confirmPassword": "secret123",
                  "email": "http_u3@example.com",
                  "phone": "13900139000",
                  "captcha": "ABCD",
                  "captchaUuid": "uuid-3"
                }
                """;
        String user4DupPhonePayload = """
                {
                  "username": "http_u4",
                  "password": "secret123",
                  "confirmPassword": "secret123",
                  "email": "http_u4@example.com",
                  "phone": "13900139000",
                  "captcha": "ABCD",
                  "captchaUuid": "uuid-4"
                }
                """;

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(user1Payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.username").value("http_u1"))
                .andExpect(jsonPath("$.data.phone").doesNotExist());

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(user2Payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.username").value("http_u2"))
                .andExpect(jsonPath("$.data.phone").doesNotExist());

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(user3Payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.phone").value("13900139000"));

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(user4DupPhonePayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("手机号已被注册"));

        assertEquals(3, storedUsers.size());
        assertNull(storedUsers.get(0).getPhone());
        assertNull(storedUsers.get(1).getPhone());
        assertEquals("13900139000", storedUsers.get(2).getPhone());
    }
}
