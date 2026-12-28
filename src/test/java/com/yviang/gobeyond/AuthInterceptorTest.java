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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.AsyncHandlerInterceptor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

/**
 * {@link AuthInterceptor} 异步 SSE 线程清理与可选鉴权防跨用户串号回归测试。
 */
@ExtendWith(MockitoExtension.class)
class AuthInterceptorTest {

    @Mock
    private UserService userService;

    private AuthInterceptor authInterceptor;
    private User alice;
    private String aliceToken;
    private User bob;
    private String bobToken;

    @BeforeEach
    void setUp() {
        authInterceptor = new AuthInterceptor(userService, new ObjectMapper());
        UserContext.clear();

        alice = new User();
        alice.setId(42L);
        alice.setUsername("alice");
        alice.setStatus(1);
        alice.setRole(0);
        aliceToken = JwtUtil.generateToken(42L, "alice");

        bob = new User();
        bob.setId(99L);
        bob.setUsername("bob");
        bob.setStatus(1);
        bob.setRole(0);
        bobToken = JwtUtil.generateToken(99L, "bob");
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void implementsAsyncHandlerInterceptor_andAfterConcurrentHandlingStartedClearsUserContext() throws Exception {
        assertInstanceOf(AsyncHandlerInterceptor.class, authInterceptor,
                "AuthInterceptor 必须实现 AsyncHandlerInterceptor 以清理异步 SSE 初始容器线程");

        when(userService.getById(42L)).thenReturn(alice);

        MockHttpServletRequest sseRequest = new MockHttpServletRequest("POST", "/api/ai/chat/stream");
        sseRequest.addHeader("Authorization", "Bearer " + aliceToken);
        MockHttpServletResponse sseResponse = new MockHttpServletResponse();

        assertTrue(authInterceptor.preHandle(sseRequest, sseResponse, new Object()));
        assertNotNull(UserContext.get(), "登录用户访问 SSE 流接口时应绑定当前用户上下文");
        assertEquals(42L, UserContext.getCurrentUserId());

        // Spring MVC 异步分发（SseEmitter）交出 Tomcat 工作线程时回调 afterConcurrentHandlingStarted
        authInterceptor.afterConcurrentHandlingStarted(sseRequest, sseResponse, new Object());
        assertNull(UserContext.get(), "afterConcurrentHandlingStarted 必须立即清理 ThreadLocal 防止线程复用串号");
        assertNull(UserContext.getCurrentUserId());
    }

    @Test
    void staleUserContextIsCleared_whenAnonymousRequestsHitOptionalAuthEndpoints() throws Exception {
        // 1. GET /api/recommendations/personalized
        UserContext.set(alice);
        MockHttpServletRequest recReq = new MockHttpServletRequest("GET", "/api/recommendations/personalized");
        MockHttpServletResponse recResp = new MockHttpServletResponse();
        assertTrue(authInterceptor.preHandle(recReq, recResp, new Object()));
        assertNull(UserContext.get(), "匿名访问 /api/recommendations/personalized 必须清空前序线程残留 UserContext");

        // 2. POST /api/recommendations/events
        UserContext.set(alice);
        MockHttpServletRequest eventReq = new MockHttpServletRequest("POST", "/api/recommendations/events");
        MockHttpServletResponse eventResp = new MockHttpServletResponse();
        assertTrue(authInterceptor.preHandle(eventReq, eventResp, new Object()));
        assertNull(UserContext.get(), "匿名访问 /api/recommendations/events 必须清空前序线程残留 UserContext");

        // 3. POST /api/ai/chat
        UserContext.set(alice);
        MockHttpServletRequest aiChatReq = new MockHttpServletRequest("POST", "/api/ai/chat");
        MockHttpServletResponse aiChatResp = new MockHttpServletResponse();
        assertTrue(authInterceptor.preHandle(aiChatReq, aiChatResp, new Object()));
        assertNull(UserContext.get(), "匿名访问 /api/ai/chat 必须清空前序线程残留 UserContext");

        // 4. POST /api/ai/chat/stream
        UserContext.set(alice);
        MockHttpServletRequest aiStreamReq = new MockHttpServletRequest("POST", "/api/ai/chat/stream");
        MockHttpServletResponse aiStreamResp = new MockHttpServletResponse();
        assertTrue(authInterceptor.preHandle(aiStreamReq, aiStreamResp, new Object()));
        assertNull(UserContext.get(), "匿名访问 /api/ai/chat/stream 必须清空前序线程残留 UserContext");
    }

    @Test
    void staleUserContextIsCleared_whenOptionalAuthReceivesInvalidTokenOrMissingOrDisabledUser() throws Exception {
        // 1. 无效 Token（分别验证三大可选鉴权路径）
        String[][] optionalEndpoints = {
                {"GET", "/api/recommendations/personalized"},
                {"POST", "/api/recommendations/events"},
                {"POST", "/api/ai/chat"}
        };
        for (String[] ep : optionalEndpoints) {
            UserContext.set(alice);
            MockHttpServletRequest req = new MockHttpServletRequest(ep[0], ep[1]);
            req.addHeader("Authorization", "Bearer invalid.jwt.token");
            MockHttpServletResponse resp = new MockHttpServletResponse();

            assertTrue(authInterceptor.preHandle(req, resp, new Object()));
            assertNull(UserContext.get(), "无效 Token 访问 " + ep[0] + " " + ep[1] + " 必须保持 UserContext 为 null");
        }

        // 2. 合法签名 Token 但用户不存在
        String ghostToken = JwtUtil.generateToken(777L, "ghost");
        when(userService.getById(777L)).thenReturn(null);
        for (String[] ep : optionalEndpoints) {
            UserContext.set(alice);
            MockHttpServletRequest req = new MockHttpServletRequest(ep[0], ep[1]);
            req.addHeader("Authorization", "Bearer " + ghostToken);
            MockHttpServletResponse resp = new MockHttpServletResponse();

            assertTrue(authInterceptor.preHandle(req, resp, new Object()));
            assertNull(UserContext.get(), "不存在用户的 Token 访问 " + ep[0] + " " + ep[1] + " 必须保持 UserContext 为 null");
        }

        // 3. 合法签名 Token 但用户已被禁用（status = 0）
        User disabledUser = new User();
        disabledUser.setId(888L);
        disabledUser.setUsername("disabled");
        disabledUser.setStatus(0);
        String disabledToken = JwtUtil.generateToken(888L, "disabled");
        when(userService.getById(888L)).thenReturn(disabledUser);

        UserContext.set(alice);
        MockHttpServletRequest disabledReq = new MockHttpServletRequest("POST", "/api/ai/chat");
        disabledReq.addHeader("Authorization", "Bearer " + disabledToken);
        assertTrue(authInterceptor.preHandle(disabledReq, new MockHttpServletResponse(), new Object()));
        assertNull(UserContext.get(), "被禁用用户访问可选鉴权接口必须保持 UserContext 为 null");

        // 4. userService 查询抛出异常时同样清空并降级匿名
        when(userService.getById(99L)).thenThrow(new RuntimeException("db timeout"));
        UserContext.set(alice);
        MockHttpServletRequest exReq = new MockHttpServletRequest("GET", "/api/recommendations/personalized");
        exReq.addHeader("Authorization", "Bearer " + bobToken);
        assertTrue(authInterceptor.preHandle(exReq, new MockHttpServletResponse(), new Object()));
        assertNull(UserContext.get(), "可选鉴权查询异常时必须清空残留 UserContext 并降级匿名");
    }

    @Test
    void staleUserContextIsCleared_forPublicOptionsStrictRejected_andReplacedByNewValidUser() throws Exception {
        // 1. OPTIONS 预检请求同样清空残留上下文
        UserContext.set(alice);
        MockHttpServletRequest optionsReq = new MockHttpServletRequest("OPTIONS", "/api/ai/chat/stream");
        assertTrue(authInterceptor.preHandle(optionsReq, new MockHttpServletResponse(), new Object()));
        assertNull(UserContext.get());

        // 2. 公开只读接口同样清空残留上下文
        UserContext.set(alice);
        MockHttpServletRequest publicReq = new MockHttpServletRequest("GET", "/api/banners");
        assertTrue(authInterceptor.preHandle(publicReq, new MockHttpServletResponse(), new Object()));
        assertNull(UserContext.get());

        // 3. 严格鉴权接口匿名被拒 401 且不得残留上一用户身份
        UserContext.set(alice);
        MockHttpServletRequest strictReq = new MockHttpServletRequest("GET", "/api/favorites");
        MockHttpServletResponse strictResp = new MockHttpServletResponse();
        assertFalse(authInterceptor.preHandle(strictReq, strictResp, new Object()));
        assertEquals(401, strictResp.getStatus());
        assertNull(UserContext.get());

        // 4. 线程复用时若新请求携带 Bob 合法 Token，应替换为 Bob 并在 afterCompletion 后清空
        when(userService.getById(99L)).thenReturn(bob);
        UserContext.set(alice);
        MockHttpServletRequest bobReq = new MockHttpServletRequest("POST", "/api/ai/chat");
        bobReq.addHeader("Authorization", "Bearer " + bobToken);
        assertTrue(authInterceptor.preHandle(bobReq, new MockHttpServletResponse(), new Object()));
        assertEquals(99L, UserContext.getCurrentUserId());

        authInterceptor.afterCompletion(bobReq, new MockHttpServletResponse(), new Object(), null);
        assertNull(UserContext.get());
    }

    @Test
    void mockMvcSseAsyncDispatch_clearsUserContextOnInitialThread_preventingCrossUserLeakage() throws Exception {
        when(userService.getById(42L)).thenReturn(alice);
        AtomicReference<Long> capturedUserIdInController = new AtomicReference<>();

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DummySseController(capturedUserIdInController))
                .addInterceptors(authInterceptor)
                .build();

        // 登录用户发起 SSE 异步请求：控制器执行期可读取到 Alice 身份，异步启动释放初始线程后 ThreadLocal 立即清空
        mockMvc.perform(post("/api/ai/chat/stream")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(request().asyncStarted());

        assertEquals(42L, capturedUserIdInController.get(), "SSE 控制器执行期间应获取到登录用户 ID");
        assertNull(UserContext.get(), "Spring MVC 触发 afterConcurrentHandlingStarted 后，初始容器线程必须已清空 UserContext");
    }

    @RestController
    private static class DummySseController {
        private final AtomicReference<Long> capturedUserId;

        private DummySseController(AtomicReference<Long> capturedUserId) {
            this.capturedUserId = capturedUserId;
        }

        @PostMapping("/api/ai/chat/stream")
        public SseEmitter stream() {
            capturedUserId.set(UserContext.getCurrentUserId());
            return new SseEmitter(5_000L);
        }
    }
}
