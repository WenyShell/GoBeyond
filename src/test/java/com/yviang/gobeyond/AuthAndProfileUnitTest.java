package com.yviang.gobeyond;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.common.CaptchaUtil;
import com.yviang.gobeyond.common.JwtUtil;
import com.yviang.gobeyond.controller.BannerController;
import com.yviang.gobeyond.controller.DestinationController;
import com.yviang.gobeyond.controller.ItineraryController;
import com.yviang.gobeyond.controller.TagController;
import com.yviang.gobeyond.controller.TourController;
import com.yviang.gobeyond.controller.UserController;
import com.yviang.gobeyond.dto.PageResult;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.GlobalExceptionHandler;
import com.yviang.gobeyond.interceptor.AuthInterceptor;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.mapper.UserMapper;
import com.yviang.gobeyond.service.BannerService;
import com.yviang.gobeyond.service.DestinationService;
import com.yviang.gobeyond.service.EmailService;
import com.yviang.gobeyond.service.ItineraryService;
import com.yviang.gobeyond.service.TagService;
import com.yviang.gobeyond.service.TourService;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AuthAndProfileUnitTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private EmailService emailService;
    @Mock
    private VerificationCodeService verificationCodeService;
    @Mock
    private CaptchaUtil captchaUtil;
    @Mock
    private BannerService bannerService;
    @Mock
    private DestinationService destinationService;
    @Mock
    private TourService tourService;
    @Mock
    private TagService tagService;
    @Mock
    private ItineraryService itineraryService;

    private MockMvc mockMvc;
    private User activeUser;
    private String validToken;

    @BeforeEach
    void setUp() {
        UserServiceImpl userService = new UserServiceImpl(userMapper, emailService, verificationCodeService);
        AuthInterceptor authInterceptor = new AuthInterceptor(userService, new ObjectMapper());

        mockMvc = MockMvcBuilders.standaloneSetup(
                        new UserController(userService, captchaUtil),
                        new BannerController(bannerService),
                        new DestinationController(destinationService),
                        new TourController(tourService),
                        new TagController(tagService),
                        new ItineraryController(itineraryService)
                )
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(authInterceptor)
                .build();

        activeUser = new User();
        activeUser.setId(42L);
        activeUser.setUsername("alice");
        activeUser.setEmail("alice@example.com");
        activeUser.setRole(0);
        activeUser.setStatus(1);

        validToken = JwtUtil.generateToken(activeUser.getId(), activeUser.getUsername());
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void anonymousGetPublicReadOnlyEndpoints_areAllowed() throws Exception {
        when(bannerService.getValidBanners()).thenReturn(Collections.emptyList());
        when(destinationService.getAllActive()).thenReturn(Collections.emptyList());
        when(tourService.queryTours(any())).thenReturn(PageResult.of(Collections.emptyList(), 0, 1, 12));
        when(tagService.getAllTags()).thenReturn(Collections.emptyList());
        when(itineraryService.getByTourId(1L)).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/banners")).andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(get("/api/destinations")).andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(get("/api/tours")).andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(get("/api/tags")).andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(get("/api/itineraries/tour/1")).andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void anonymousProtectedAndFuzzyLoginPath_areRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/users/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        mockMvc.perform(put("/api/users/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"avatar\":\"/images/gobeyond/default-cover.jpg\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        // 禁止 POST 方法穿透公开只读前缀、禁止模糊包含 /login 的路径被错误放行（直接验证拦截器逻辑）
        AuthInterceptor directInterceptor = new AuthInterceptor(
                new UserServiceImpl(userMapper, emailService, verificationCodeService),
                new ObjectMapper()
        );
        org.springframework.mock.web.MockHttpServletRequest postToursReq =
                new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/tours");
        org.springframework.mock.web.MockHttpServletResponse postToursResp =
                new org.springframework.mock.web.MockHttpServletResponse();
        assertFalse(directInterceptor.preHandle(postToursReq, postToursResp, new Object()));
        assertEquals(401, postToursResp.getStatus());

        org.springframework.mock.web.MockHttpServletRequest fuzzyLoginReq =
                new org.springframework.mock.web.MockHttpServletRequest("GET", "/api/users/profile/login");
        org.springframework.mock.web.MockHttpServletResponse fuzzyLoginResp =
                new org.springframework.mock.web.MockHttpServletResponse();
        assertFalse(directInterceptor.preHandle(fuzzyLoginReq, fuzzyLoginResp, new Object()));
        assertEquals(401, fuzzyLoginResp.getStatus());
    }

    @Test
    void updateProfile_preventsIdorAndSensitiveFieldTampering_andSupportsAvatarOnlyUpdate() throws Exception {
        User refreshed = new User();
        refreshed.setId(42L);
        refreshed.setUsername("alice");
        refreshed.setEmail("alice@example.com");
        refreshed.setAvatar("/images/gobeyond/default-cover.jpg");
        refreshed.setRealName("爱丽丝");
        refreshed.setRole(0);
        refreshed.setStatus(1);
        refreshed.setPassword("encoded_secret");

        when(userMapper.selectById(42L)).thenReturn(activeUser, refreshed);
        when(userMapper.update(any(User.class))).thenReturn(1);

        String maliciousPayload = """
                {
                  "id": 9999,
                  "username": "admin_hacked",
                  "role": 1,
                  "status": 0,
                  "password": "hacked_password",
                  "avatar": "/images/gobeyond/default-cover.jpg",
                  "realName": "爱丽丝"
                }
                """;

        mockMvc.perform(put("/api/users/profile")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(maliciousPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(42))
                .andExpect(jsonPath("$.data.avatar").value("/images/gobeyond/default-cover.jpg"))
                .andExpect(jsonPath("$.data.role").value(0))
                .andExpect(jsonPath("$.data.password").doesNotExist());

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).update(captor.capture());
        User updatedArg = captor.getValue();
        assertEquals(42L, updatedArg.getId());
        assertNull(updatedArg.getUsername());
        assertNull(updatedArg.getRole());
        assertNull(updatedArg.getStatus());
        assertNull(updatedArg.getPassword());
        assertEquals("/images/gobeyond/default-cover.jpg", updatedArg.getAvatar());
        assertEquals("爱丽丝", updatedArg.getRealName());
    }

    @Test
    void updateProfile_supportsAvatarOnlyLongUrlAndDataUrlWithoutTouchingEmailOrPhone() throws Exception {
        String longAvatarUrl = "https://cdn.example.com/avatars/wyx12345/profile?" + "sig=".repeat(180);
        assertTrue(longAvatarUrl.length() > 500, "测试用头像 URL 应超过旧 VARCHAR(500) 限制");

        User refreshedLongUrl = new User();
        refreshedLongUrl.setId(42L);
        refreshedLongUrl.setUsername("alice");
        refreshedLongUrl.setEmail("alice@example.com");
        refreshedLongUrl.setPhone("18912916673");
        refreshedLongUrl.setAvatar(longAvatarUrl);
        refreshedLongUrl.setRole(0);
        refreshedLongUrl.setStatus(1);

        when(userMapper.selectById(42L)).thenReturn(activeUser, refreshedLongUrl);
        when(userMapper.update(any(User.class))).thenReturn(1);

        mockMvc.perform(put("/api/users/profile")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"avatar\":\"" + longAvatarUrl + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.avatar").value(longAvatarUrl))
                .andExpect(jsonPath("$.data.email").value("alice@example.com"));

        ArgumentCaptor<User> longUrlCaptor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).update(longUrlCaptor.capture());
        User capturedLong = longUrlCaptor.getValue();
        assertEquals(longAvatarUrl, capturedLong.getAvatar());
        assertNull(capturedLong.getEmail(), "仅更新头像时不得修改 email");
        assertNull(capturedLong.getPhone(), "仅更新头像时不得修改 phone");

        // 再验证前端本地上传图片生成的 Base64 Data URL（> 1000 字符）
        reset(userMapper);
        String base64DataUrl = "data:image/png;base64," + "A".repeat(2048);
        User refreshedDataUrl = new User();
        refreshedDataUrl.setId(42L);
        refreshedDataUrl.setUsername("alice");
        refreshedDataUrl.setEmail("alice@example.com");
        refreshedDataUrl.setAvatar(base64DataUrl);
        refreshedDataUrl.setRole(0);
        refreshedDataUrl.setStatus(1);

        when(userMapper.selectById(42L)).thenReturn(activeUser, refreshedDataUrl);
        when(userMapper.update(any(User.class))).thenReturn(1);

        mockMvc.perform(put("/api/users/profile")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"avatar\":\"" + base64DataUrl + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.avatar").value(base64DataUrl));

        ArgumentCaptor<User> dataUrlCaptor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).update(dataUrlCaptor.capture());
        assertEquals(base64DataUrl, dataUrlCaptor.getValue().getAvatar());
        assertNull(dataUrlCaptor.getValue().getEmail());
        assertNull(dataUrlCaptor.getValue().getPhone());
    }

    @Test
    void updateProfile_blankPhoneEmailPreferencesNormalizedToNull_andFullProfileUpdateSucceeds() throws Exception {
        User refreshed = new User();
        refreshed.setId(42L);
        refreshed.setUsername("alice");
        refreshed.setEmail("alice@example.com");
        refreshed.setRealName("wyx12345");
        refreshed.setAvatar("/images/gobeyond/dest-dali.jpg");
        refreshed.setRole(0);
        refreshed.setStatus(1);

        when(userMapper.selectById(42L)).thenReturn(activeUser, refreshed);
        when(userMapper.update(any(User.class))).thenReturn(1);

        // 传入空白 phone/email/preferences，避免写入空串触发唯一索引或 JSON 约束失败
        String blankFieldsPayload = """
                {
                  "realName": "wyx12345",
                  "phone": "   ",
                  "email": "",
                  "preferences": "  ",
                  "avatar": "/images/gobeyond/dest-dali.jpg"
                }
                """;

        mockMvc.perform(put("/api/users/profile")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(blankFieldsPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.realName").value("wyx12345"))
                .andExpect(jsonPath("$.data.avatar").value("/images/gobeyond/dest-dali.jpg"));

        ArgumentCaptor<User> blankCaptor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).update(blankCaptor.capture());
        User blankArg = blankCaptor.getValue();
        assertNull(blankArg.getPhone(), "空白 phone 必须归一化为 null，禁止写入空串");
        assertNull(blankArg.getEmail(), "空白 email 必须归一化为 null，禁止覆盖原邮箱");
        assertNull(blankArg.getPreferences(), "空白 preferences 必须归一化为 null，避免 JSON 列报错");
        assertEquals("wyx12345", blankArg.getRealName());
        assertEquals("/images/gobeyond/dest-dali.jpg", blankArg.getAvatar());

        // 完整资料更新
        reset(userMapper);
        User fullRefreshed = new User();
        fullRefreshed.setId(42L);
        fullRefreshed.setUsername("alice");
        fullRefreshed.setEmail("alice.new@example.com");
        fullRefreshed.setPhone("13900001111");
        fullRefreshed.setRealName("远方旅人");
        fullRefreshed.setAvatar("https://images.example.com/avatar.png");
        fullRefreshed.setRole(0);
        fullRefreshed.setStatus(1);

        when(userMapper.selectById(42L)).thenReturn(activeUser, fullRefreshed);
        when(userMapper.selectByEmail("alice.new@example.com")).thenReturn(null);
        when(userMapper.selectByPhone("13900001111")).thenReturn(null);
        when(userMapper.update(any(User.class))).thenReturn(1);

        String fullPayload = """
                {
                  "realName": "远方旅人",
                  "email": "alice.new@example.com",
                  "phone": "13900001111",
                  "avatar": "https://images.example.com/avatar.png"
                }
                """;

        mockMvc.perform(put("/api/users/profile")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fullPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.email").value("alice.new@example.com"))
                .andExpect(jsonPath("$.data.phone").value("13900001111"))
                .andExpect(jsonPath("$.data.realName").value("远方旅人"));
    }
}
