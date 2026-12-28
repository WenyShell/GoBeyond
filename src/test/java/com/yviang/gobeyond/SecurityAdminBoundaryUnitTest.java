package com.yviang.gobeyond;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.common.JwtUtil;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.interceptor.AuthInterceptor;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * 共享 AuthInterceptor 管理员边界、可选鉴权与 SSE ThreadLocal 清理契约回归测试。
 */
@ExtendWith(MockitoExtension.class)
class SecurityAdminBoundaryUnitTest {

    @Mock
    private UserService userService;

    private AuthInterceptor interceptor;
    private User admin;
    private User normalUser;
    private String adminToken;
    private String userToken;

    @BeforeEach
    void setUp() {
        interceptor = new AuthInterceptor(userService, new ObjectMapper());
        UserContext.clear();
        admin = user(1L, "admin", 1, 1);
        normalUser = user(2L, "traveler", 0, 1);
        adminToken = JwtUtil.generateToken(1L, "admin");
        userToken = JwtUtil.generateToken(2L, "traveler");
        lenient().when(userService.getById(1L)).thenReturn(admin);
        lenient().when(userService.getById(2L)).thenReturn(normalUser);    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private static User user(Long id, String name, Integer role, int status) {
        User u = new User();
        u.setId(id);
        u.setUsername(name);
        u.setRole(role);
        u.setStatus(status);
        return u;
    }

    @Test
    void fourAiConfigEndpoints_enforceAdminRoleWith401And403() throws Exception {
        String[][] adminEndpoints = {
                {"GET", "/api/ai/config"},
                {"PUT", "/api/ai/config"},
                {"POST", "/api/ai/config/reset"},
                {"POST", "/api/ai/config/test"}
        };
        for (String[] ep : adminEndpoints) {
            // 未登录统一 401 + code 401
            MockHttpServletRequest anonymous = new MockHttpServletRequest(ep[0], ep[1]);
            MockHttpServletResponse anonResp = new MockHttpServletResponse();
            assertFalse(interceptor.preHandle(anonymous, anonResp, new Object()), ep[0] + " " + ep[1]);
            assertEquals(401, anonResp.getStatus());
            assertTrue(anonResp.getContentAsString().contains("\"code\":401"));
            assertNull(UserContext.get());

            // 已登录非管理员统一 403 + code 403
            MockHttpServletRequest normal = new MockHttpServletRequest(ep[0], ep[1]);
            normal.addHeader("Authorization", "Bearer " + userToken);
            MockHttpServletResponse normalResp = new MockHttpServletResponse();
            assertFalse(interceptor.preHandle(normal, normalResp, new Object()), ep[0] + " " + ep[1]);
            assertEquals(403, normalResp.getStatus());
            assertTrue(normalResp.getContentAsString().contains("\"code\":403"));
            assertNull(UserContext.get());

            // 管理员放行并绑定上下文
            MockHttpServletRequest privileged = new MockHttpServletRequest(ep[0], ep[1]);
            privileged.addHeader("Authorization", "Bearer " + adminToken);
            MockHttpServletResponse adminResp = new MockHttpServletResponse();
            assertTrue(interceptor.preHandle(privileged, adminResp, new Object()), ep[0] + " " + ep[1]);
            assertEquals(1L, UserContext.getCurrentUserId());
            interceptor.afterCompletion(privileged, adminResp, new Object(), null);
        }
    }

    @Test
    void nullableRoleIsNotAdmin_andDisabledUserStillRejected401() throws Exception {
        User roleless = user(3L, "roleless", null, 1);
        when(userService.getById(3L)).thenReturn(roleless);
        String token = JwtUtil.generateToken(3L, "roleless");

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/ai/config");
        req.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(req, resp, new Object()));
        assertEquals(403, resp.getStatus());
        assertTrue(resp.getContentAsString().contains("\"code\":403"));

        User disabled = user(4L, "disabled", 1, 0);
        when(userService.getById(4L)).thenReturn(disabled);
        MockHttpServletRequest disabledReq = new MockHttpServletRequest("GET", "/api/ai/config");
        disabledReq.addHeader("Authorization", "Bearer " + JwtUtil.generateToken(4L, "disabled"));
        MockHttpServletResponse disabledResp = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(disabledReq, disabledResp, new Object()));
        assertEquals(401, disabledResp.getStatus());
    }

    @Test
    void optionalAuthAndStrictConfirmEndpoints_keepAgreedBoundaries() throws Exception {
        // 可选鉴权：仅 chat / chat/stream 匿名可访问，携带有效 Token 绑定用户
        String[][] optional = {
                {"POST", "/api/ai/chat"},
                {"POST", "/api/ai/chat/stream"}
        };
        for (String[] ep : optional) {
            UserContext.set(normalUser);
            MockHttpServletRequest anon = new MockHttpServletRequest(ep[0], ep[1]);
            assertTrue(interceptor.preHandle(anon, new MockHttpServletResponse(), new Object()));
            assertNull(UserContext.get(), "可选鉴权匿名请求必须清理前序残留 UserContext");

            MockHttpServletRequest auth = new MockHttpServletRequest(ep[0], ep[1]);
            auth.addHeader("Authorization", "Bearer " + userToken);
            assertTrue(interceptor.preHandle(auth, new MockHttpServletResponse(), new Object()));
            assertEquals(2L, UserContext.getCurrentUserId());
        }

        // 严格登录：AI 两步确认与会话清理匿名必须 401，登录后放行
        for (String[] ep : new String[][]{
                {"POST", "/api/ai/actions/confirm-order"},
                {"POST", "/api/ai/actions/confirm-inquiry"},
                {"DELETE", "/api/ai/sessions/session-1"}}) {
            MockHttpServletRequest req = new MockHttpServletRequest(ep[0], ep[1]);
            MockHttpServletResponse resp = new MockHttpServletResponse();
            assertFalse(interceptor.preHandle(req, resp, new Object()), ep[0] + " " + ep[1]);
            assertEquals(401, resp.getStatus());
            assertTrue(resp.getContentAsString().contains("\"code\":401"));
            assertNull(UserContext.get());

            MockHttpServletRequest auth = new MockHttpServletRequest(ep[0], ep[1]);
            auth.addHeader("Authorization", "Bearer " + userToken);
            assertTrue(interceptor.preHandle(auth, new MockHttpServletResponse(), new Object()), ep[0] + " " + ep[1]);
            assertEquals(2L, UserContext.getCurrentUserId());
        }

        // 公开认证路径仅精确放行 send-code / reset
        assertTrue(interceptor.preHandle(new MockHttpServletRequest("POST", "/api/users/forgot-password/send-code"),
                new MockHttpServletResponse(), new Object()));
        assertTrue(interceptor.preHandle(new MockHttpServletRequest("POST", "/api/users/forgot-password/reset"),
                new MockHttpServletResponse(), new Object()));
        MockHttpServletResponse forged = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(new MockHttpServletRequest("POST", "/api/users/forgot-password/anything-else"),
                forged, new Object()));
        assertEquals(401, forged.getStatus());
    }

    @Test
    void sseAsyncAndSyncCompletion_clearUserContextToPreventCrossUserLeakage() throws Exception {
        MockHttpServletRequest sse = new MockHttpServletRequest("POST", "/api/ai/chat/stream");
        sse.addHeader("Authorization", "Bearer " + userToken);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        assertTrue(interceptor.preHandle(sse, resp, new Object()));
        assertEquals(2L, UserContext.getCurrentUserId());
        interceptor.afterConcurrentHandlingStarted(sse, resp, new Object());
        assertNull(UserContext.get());

        MockHttpServletRequest adminReq = new MockHttpServletRequest("GET", "/api/ai/config");
        adminReq.addHeader("Authorization", "Bearer " + adminToken);
        assertTrue(interceptor.preHandle(adminReq, new MockHttpServletResponse(), new Object()));
        assertEquals(1L, UserContext.getCurrentUserId());
        interceptor.afterCompletion(adminReq, new MockHttpServletResponse(), new Object(), null);
        assertNull(UserContext.get());
    }
}
