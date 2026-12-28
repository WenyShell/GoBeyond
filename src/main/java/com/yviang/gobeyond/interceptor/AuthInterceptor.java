package com.yviang.gobeyond.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.common.JwtUtil;
import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.AsyncHandlerInterceptor;

import java.io.PrintWriter;
import java.util.List;
import java.util.Set;

/**
 * 全局 JWT 认证与可选鉴权拦截器。
 *
 * <p><b>鉴权优先级与安全语义</b>（按 {@link #preHandle} 执行顺序）：</p>
 * <ol>
 *   <li>入口首行无条件执行 {@link UserContext#clear()} 防御性清理，确保复用线程绝不继承前序请求身份；</li>
 *   <li>放行 CORS 预检 {@code OPTIONS} 请求；</li>
 *   <li><b>推荐与线路可选鉴权白名单</b>（优先于公开只读放行）：允许匿名访问，若携带有效 Bearer Token
 *       则自动绑定 {@link UserContext}，缺失、无效/过期或用户不可用时显式清空并静默降级为匿名态；</li>
 *   <li><b>公开只读与认证入口白名单</b>：按 HTTP Method 精确匹配，严禁放行非公开写操作；</li>
 *   <li><b>AI 助理可选鉴权白名单</b>：同样支持有效 Token 绑定上下文、无效 Token 显式清空并静默匿名；</li>
 *   <li><b>严格鉴权路径</b>（如个人资料、订单、咨询、收藏、偏好设置、AI 写操作确认）：必须携带有效且启用状态的
 *       Bearer Token，否则返回 HTTP 401 JSON 响应。</li>
 * </ol>
 *
 * <p><b>线程安全与异步 SSE 清理契约</b>：实现 {@link AsyncHandlerInterceptor}，形成三层 {@code ThreadLocal} 清理防线：</p>
 * <ul>
 *   <li>{@link #preHandle} 入口首行先清理，避免任何历史残留污染当前请求；</li>
 *   <li>{@link #afterConcurrentHandlingStarted} 在 Spring MVC 异步请求（如 {@code POST /api/ai/chat/stream}
 *       返回 {@code SseEmitter}）交出初始 Servlet 工作线程前立即清理 {@link UserContext}，
 *       防止因异步分发跳过初始线程 {@link #afterCompletion} 而引发跨用户身份串号；</li>
 *   <li>{@link #afterCompletion} 在同步请求完成或异步最终派发结束时兜底清理 {@link UserContext}。</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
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

    private final UserService userService;
    private final ObjectMapper objectMapper;

    /**
     * 请求前置鉴权拦截：入口首行防御性清理 {@link UserContext}，再按优先级执行可选鉴权、公开白名单放行或严格 JWT 校验。
     *
     * @param request  HTTP 请求对象
     * @param response HTTP 响应对象
     * @param handler  目标处理器
     * @return {@code true} 放行，{@code false} 拦截并已写入 401 响应体
     * @throws Exception 响应写出异常
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 无条件防御性清理 ThreadLocal，确保复用线程绝不继承上一请求的登录身份
        UserContext.clear();

        String method = request.getMethod();
        // 跨域预检请求直接放行
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }

        String normalizedPath = normalizePath(request.getRequestURI());

        // 1. 推荐系统与个性化线路可选鉴权白名单（必须位于 isPublicEndpoint 之前，确保 GET /api/tours 与 /api/tours/recommended 能绑定登录画像）
        if (isOptionalAuthRecommendationEndpoint(method, normalizedPath)) {
            tryBindOptionalUser(request);
            return true;
        }

        // 2. 精确白名单放行（区分 HTTP Method，绝不放行非公开写操作）
        if (isPublicEndpoint(method, normalizedPath)) {
            return true;
        }

        // 3. AI 可选鉴权路径：允许匿名访问；若携带有效 Bearer Token 则绑定 UserContext，无效/过期 Token 静默按匿名处理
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
        if (userId != null) {
            User user = userService.getById(userId);
            if (user != null && Integer.valueOf(1).equals(user.getStatus())) {
                UserContext.set(user);
                return true;
            }
        }

        writeErrorResponse(response, 401, "用户不存在或已被禁用");
        return false;
    }

    /**
     * Spring MVC 异步请求（如 SSE {@code SseEmitter} 流式响应）交出初始 Servlet 工作线程时立即清理
     * {@link UserContext}，防止因异步分发不触发初始线程 {@link #afterCompletion} 而导致跨用户身份串号。
     */
    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        UserContext.clear();
    }

    /**
     * 同步请求完成或异步请求最终派发完成后强制清理当前线程的 {@link UserContext}，避免线程池复用泄漏上下文。
     */
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        UserContext.clear();
    }

    /**
     * 判断是否为推荐与线路精准可选鉴权端点（仅精确放行指定 Method 与路径，不含偏好设置与收藏写接口）。
     */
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

    /**
     * 判断是否为免登录公开端点（区分 POST 认证入口与 GET/HEAD 只读公开资源）。
     */
    private boolean isPublicEndpoint(String method, String path) {
        if ("POST".equalsIgnoreCase(method)) {
            if (PUBLIC_POST_EXACT_PATHS.contains(path)) {
                return true;
            }
            return path.startsWith("/api/users/forgot-password/");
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

    /**
     * 判断是否为 AI 助理可选鉴权端点（注意：confirm-order / confirm-inquiry 不在此列，受严格鉴权保护）。
     */
    private boolean isOptionalAuthAiEndpoint(String method, String path) {
        if ("POST".equalsIgnoreCase(method)) {
            return "/api/ai/chat".equals(path)
                    || "/api/ai/chat/stream".equals(path)
                    || "/api/ai/config/test".equals(path)
                    || "/api/ai/config/reset".equals(path);
        }
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)) {
            return "/api/ai/config".equals(path);
        }
        if ("PUT".equalsIgnoreCase(method)) {
            return "/api/ai/config".equals(path);
        }
        if ("DELETE".equalsIgnoreCase(method)) {
            return path.startsWith("/api/ai/sessions/") && path.length() > "/api/ai/sessions/".length();
        }
        return false;
    }

    /**
     * 尝试解析 Bearer Token 并绑定启用状态的用户至 {@link UserContext}；
     * 无 Token、Token 无效/过期、用户不存在/被禁用或查询异常时均显式执行 {@link UserContext#clear()} 并静默降级为匿名态。
     */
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
            // 可选鉴权接口遇到无效、过期或查询异常 Token 时显式清空上下文并静默按匿名处理，不中断请求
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
        if (token != null && token.startsWith("Bearer ")) {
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
        writer.close();
    }
}
