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
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.PrintWriter;
import java.util.List;
import java.util.Set;

/**
 * JWT认证拦截器
 */
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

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

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String method = request.getMethod();
        // 跨域预检请求直接放行
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }

        String normalizedPath = normalizePath(request.getRequestURI());

        // 精确白名单放行（区分 HTTP Method，绝不放行非公开写操作）
        if (isPublicEndpoint(method, normalizedPath)) {
            return true;
        }

        // AI 可选鉴权路径：允许匿名访问；若携带有效 Bearer Token 则绑定 UserContext，无效/过期 Token 静默按匿名处理
        if (isOptionalAuthAiEndpoint(method, normalizedPath)) {
            tryBindOptionalUser(request);
            return true;
        }

        // 获取token
        String token = getTokenFromRequest(request);
        if (token == null) {
            writeErrorResponse(response, 401, "请先登录");
            return false;
        }

        // 验证token
        if (!JwtUtil.validateToken(token)) {
            writeErrorResponse(response, 401, "token已过期或无效");
            return false;
        }

        // 设置用户信息到上下文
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

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        UserContext.clear();
    }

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

    private void tryBindOptionalUser(HttpServletRequest request) {
        String token = getTokenFromRequest(request);
        if (token == null) {
            return;
        }
        try {
            if (!JwtUtil.validateToken(token)) {
                return;
            }
            Long userId = JwtUtil.getUserIdFromToken(token);
            if (userId != null) {
                User user = userService.getById(userId);
                if (user != null && Integer.valueOf(1).equals(user.getStatus())) {
                    UserContext.set(user);
                }
            }
        } catch (Exception ignored) {
            // 可选鉴权接口遇到异常 Token 时静默按匿名处理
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
