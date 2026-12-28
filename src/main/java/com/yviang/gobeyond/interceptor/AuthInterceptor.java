package com.yviang.gobeyond.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.common.JwtUtil;
import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.AsyncHandlerInterceptor;

import java.io.PrintWriter;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 全局 JWT 认证、管理员边界与可选鉴权拦截器。
 *
 * <p><b>鉴权优先级与安全语义</b>（按 {@link #preHandle} 执行顺序）：</p>
 * <ol>
 *   <li>入口首行无条件执行 {@link UserContext#clear()}，确保复用线程绝不继承前序请求身份；</li>
 *   <li>放行 CORS 预检 {@code OPTIONS} 请求；</li>
 *   <li>推荐与线路可选鉴权白名单：匿名可用，携带有效 Bearer Token 时绑定 {@link UserContext}；</li>
 *   <li>精确公开白名单：按 HTTP Method 匹配登录/注册/找回密码入口及公开只读资源；</li>
 *   <li>AI 助理可选鉴权白名单（仅 {@code POST /api/ai/chat} 与 {@code POST /api/ai/chat/stream}）：匿名可用；</li>
 *   <li>严格鉴权路径：校验 Bearer Token 与用户启用状态，再对管理员边界校验 {@code user.getRole() == 1}，
 *       未登录/无效令牌统一 HTTP 401 + {@code code: 401}，已登录非管理员统一 HTTP 403 + {@code code: 403}。</li>
 * </ol>
 *
 * <p><b>已确认授权边界</b>：4 个 {@code /api/ai/config*} 入口由本拦截器强制 {@code role=1}；
 * {@code DELETE /api/ai/sessions/**}、{@code POST /api/ai/actions/confirm-order}、
 * {@code POST /api/ai/actions/confirm-inquiry} 必须登录；找回密码仅精确放行 {@code send-code} 与 {@code reset}。</p>
 *
 * <p><b>线程安全与异步 SSE 清理契约</b>：实现 {@link AsyncHandlerInterceptor}，通过
 * {@code preHandle} 入口清理、{@code afterConcurrentHandlingStarted} 异步交出初始线程时清理、
 * {@code afterCompletion} 最终兜底清理三层防线，杜绝 {@code ThreadLocal} 跨用户串号。</p>
 */
public class AuthInterceptor implements AsyncHandlerInterceptor {

    private static final String SIMILAR_TOUR_PREFIX = "/api/recommendations/similar/";
    private static final String SIMILAR_DEST_PREFIX = "/api/recommendations/similar-destinations/";

    private static final Set<String> PUBLIC_POST_EXACT_PATHS = Set.of(
            "/api/users/login",
            "/api/users/register",
            "/api/users/forgot-password/send-code",
            "/api/users/forgot-password/reset"
    );

    private static final Set<String> PUBLIC_GET_EXACT_PATHS = Set.of(
            "/api/users/captcha"
    );

    private static final List<String> PUBLIC_READ_ONLY_PREFIXES = List.of(
            "/api/banners",
            "/api/destinations",
            "/api/tours",
            "/api/tags",
            "/api/itineraries",
            "/api/images",
            "/images"
    );

    /** 4 个 AI 配置管理入口由共享拦截器强制要求管理员角色（role=1）。 */
    private static final Set<String> ADMIN_METHOD_PATHS = Set.of(
            "GET /api/ai/config",
            "PUT /api/ai/config",
            "POST /api/ai/config/reset",
            "POST /api/ai/config/test"
    );

    private final UserService userService;
    private final ObjectMapper objectMapper;
    private final String adminPathPrefix;

    public AuthInterceptor(UserService userService,
                           ObjectMapper objectMapper,
                           String adminPathPrefix) {
        this.userService = userService;
        this.objectMapper = objectMapper;
        this.adminPathPrefix = normalizePath(adminPathPrefix);
    }

    /** 兼容历史单元测试的构造方式，采用默认管理员路径前缀 {@code /api/admin/}。 */
    public AuthInterceptor(UserService userService, ObjectMapper objectMapper) {
        this(userService, objectMapper, "/api/admin/");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        UserContext.clear();

        String method = request.getMethod();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }

        String normalizedPath = normalizePath(request.getRequestURI());

        // 1. 推荐与线路可选鉴权：必须位于公开只读放行之前，以保证 GET /api/tours 等能绑定登录画像
        if (isOptionalAuthRecommendationEndpoint(method, normalizedPath)) {
            tryBindOptionalUser(request);
            return true;
        }

        // 2. 精确公开白名单：区分 HTTP Method，绝不放行非公开写操作
        if (isPublicEndpoint(method, normalizedPath)) {
            return true;
        }

        // 3. AI 可选鉴权（配置管理入口不在此列，受管理员边界强控）
        if (isOptionalAuthAiEndpoint(method, normalizedPath)) {
            tryBindOptionalUser(request);
            return true;
        }

        // 4. 严格鉴权：提取并验证 Bearer Token
        String token = getTokenFromRequest(request);
        if (token == null) {
            writeErrorResponse(response, 401, "请先登录");
            return false;
        }
        if (!JwtUtil.validateToken(token)) {
            writeErrorResponse(response, 401, "token已过期或无效");
            return false;
        }

        Long userId = JwtUtil.getUserIdFromToken(token);
        User user = userId == null ? null : userService.getById(userId);
        if (user == null || !Integer.valueOf(1).equals(user.getStatus())) {
            writeErrorResponse(response, 401, "用户不存在或已被禁用");
            return false;
        }

        // 5. 管理员边界：明确校验 role == 1，未登录已在上一步 401，登录态非管理员统一 403
        if (isAdminEndpoint(method, normalizedPath) && !(user.getRole() != null && user.getRole() == 1)) {
            writeErrorResponse(response, 403, "需要管理员权限");
            return false;
        }

        UserContext.set(user);
        return true;
    }

    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response, Object handler) {
        UserContext.clear();
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }

    private boolean isAdminEndpoint(String method, String path) {
        String normalizedMethod = method == null ? "" : method.toUpperCase(Locale.ROOT);
        // HEAD 由 Spring MVC 自动映射到 GET 处理器，必须与 GET 适用同一管理员边界
        boolean adminAiConfig = ("GET".equals(normalizedMethod) && (path.equals("/api/ai/config") || path.startsWith("/api/ai/config/")))
                || ("HEAD".equals(normalizedMethod) && (path.equals("/api/ai/config") || path.startsWith("/api/ai/config/")));
        return ADMIN_METHOD_PATHS.contains(normalizedMethod + " " + path)
                || adminAiConfig
                || (!adminPathPrefix.isEmpty()
                    && (path.equals(adminPathPrefix) || path.startsWith(adminPathPrefix + "/")));
    }

    private boolean isOptionalAuthRecommendationEndpoint(String method, String path) {
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)) {
            return "/api/recommendations/personalized".equals(path)
                    || (path.startsWith(SIMILAR_TOUR_PREFIX) && path.length() > SIMILAR_TOUR_PREFIX.length())
                    || (path.startsWith(SIMILAR_DEST_PREFIX) && path.length() > SIMILAR_DEST_PREFIX.length())
                    || "/api/tours".equals(path)
                    || "/api/tours/recommended".equals(path);
        }
        if ("POST".equalsIgnoreCase(method)) {
            return "/api/recommendations/events".equals(path);
        }
        return false;
    }

    private boolean isPublicEndpoint(String method, String path) {
        if ("POST".equalsIgnoreCase(method)) {
            return PUBLIC_POST_EXACT_PATHS.contains(path);
        }
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)) {
            if (PUBLIC_GET_EXACT_PATHS.contains(path)) {
                return true;
            }
            for (String prefix : PUBLIC_READ_ONLY_PREFIXES) {
                if (path.equals(prefix) || path.startsWith(prefix + "/")) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isOptionalAuthAiEndpoint(String method, String path) {
        // 仅 /chat 与 /chat/stream 保留可选鉴权；DELETE /api/ai/sessions/** 与两步确认入口一律要求登录
        return "POST".equalsIgnoreCase(method)
                && ("/api/ai/chat".equals(path) || "/api/ai/chat/stream".equals(path));
    }

    private void tryBindOptionalUser(HttpServletRequest request) {
        String token = getTokenFromRequest(request);
        if (token == null) {
            UserContext.clear();
            return;
        }
        try {
            if (!JwtUtil.validateToken(token)) {
                UserContext.clear();
                return;
            }
            Long userId = JwtUtil.getUserIdFromToken(token);
            if (userId != null) {
                User user = userService.getById(userId);
                if (user != null && Integer.valueOf(1).equals(user.getStatus())) {
                    UserContext.set(user);
                    return;
                }
            }
            UserContext.clear();
        } catch (Exception ignored) {
            UserContext.clear();
        }
    }

    private String normalizePath(String uri) {
        if (uri == null || uri.isEmpty()) {
            return "";
        }
        if (uri.length() > 1 && uri.endsWith("/")) {
            return uri.substring(0, uri.length() - 1);
        }
        return uri;
    }

    private String getTokenFromRequest(HttpServletRequest request) {
        String token = request.getHeader("Authorization");
        if (token != null && token.regionMatches(true, 0, "Bearer ", 0, 7)) {
            String extracted = token.substring(7).trim();
            return extracted.isEmpty() ? null : extracted;
        }
        return null;
    }

    private void writeErrorResponse(HttpServletResponse response, int code, String message) throws Exception {
        response.setContentType("application/json;charset=UTF-8");
        response.setStatus(code);
        Result<?> result = Result.error(code, message);
        PrintWriter writer = response.getWriter();
        writer.write(objectMapper.writeValueAsString(result));
        writer.flush();
    }
}
