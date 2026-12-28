package com.yviang.gobeyond.controller;

import com.yviang.gobeyond.ai.AiAssistantService;
import com.yviang.gobeyond.ai.AiConfigService;
import com.yviang.gobeyond.ai.AiSessionMemory.Owner;
import com.yviang.gobeyond.ai.dto.AiActionConfirmResponse;
import com.yviang.gobeyond.ai.dto.AiChatRequest;
import com.yviang.gobeyond.ai.dto.AiChatResponse;
import com.yviang.gobeyond.ai.dto.AiConfigResponse;
import com.yviang.gobeyond.ai.dto.AiConfigTestResponse;
import com.yviang.gobeyond.ai.dto.AiConfigUpdateRequest;
import com.yviang.gobeyond.common.Result;
import com.yviang.gobeyond.dto.InquiryCreateRequest;
import com.yviang.gobeyond.dto.OrderCreateRequest;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.ForbiddenException;
import com.yviang.gobeyond.exception.UnauthorizedException;
import com.yviang.gobeyond.interceptor.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * GoBeyond Spring AI 智能旅行助理 REST 控制器。
 *
 * <p><b>鉴权与访客标识契约</b>（配合 {@code AuthInterceptor} 执行）：</p>
 * <ul>
 *   <li>可选鉴权接口（匿名可用；携带有效 Bearer Token 自动绑定登录用户画像，同时读取 {@code X-Visitor-Id} 透传匿名访客会话）：
 *       {@code POST /api/ai/chat}、{@code POST /api/ai/chat/stream}；</li>
 *   <li>严格鉴权写接口（两步确认第二步，必须登录，强归属 {@link UserContext#getCurrentUserId()}）：
 *       {@code POST /api/ai/actions/confirm-order}、{@code POST /api/ai/actions/confirm-inquiry}；</li>
 *   <li>AI 配置管理接口（{@code /api/ai/config*} 四个入口）由拦截器与控制器双重校验管理员角色（{@code role=1}）；</li>
 *   <li>会话记忆按 Owner（登录用户 ID 或 Servlet HttpSession）归属隔离，跨归属访问统一返回 403。</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiAssistantController {

    private final AiAssistantService aiAssistantService;
    private final AiConfigService aiConfigService;

    /**
     * 多轮智能对话同步接口（匿名可用；携带有效 Bearer Token 自动绑定登录态，同时透传 {@code X-Visitor-Id}）。
     *
     * @param request   对话请求体（含 {@code sessionId} 与 {@code message}）
     * @param visitorId 请求头 {@code X-Visitor-Id} 提供的匿名访客标识（可选）
     * @return 统一包装后的 {@link AiChatResponse}（含 Markdown 回复、富卡片、追问与站内直达链接）
     */
    @PostMapping("/chat")
    public Result<AiChatResponse> chat(@RequestBody AiChatRequest request, HttpServletRequest servletRequest) {
        String visitorId = servletRequest.getHeader("X-Visitor-Id");
        return Result.success(aiAssistantService.chat(request, sessionOwner(servletRequest, true), visitorId));
    }

    /**
     * 兼容以匿名访客标识直接调用控制器重载的入口（非独立映射端点，保持既有调用方编译兼容）。
     */
    public Result<AiChatResponse> chat(AiChatRequest request, String visitorId) {
        return Result.success(aiAssistantService.chat(request, visitorId));
    }

    /**
     * 多轮智能对话 SSE 流式接口（依次推送 {@code status -> delta -> done} 事件，异常时推送 {@code error}）。
     *
     * <p>由于 SSE 执行切换至独立异步线程池，必须在当前 Servlet 请求线程先捕获 {@link UserContext#get()}
     * 与 {@code X-Visitor-Id} 请求头，再显式透传至 {@link AiAssistantService#chatStream(AiChatRequest, User, String)}，
     * 并在 {@code finally} 中立即清理当前 Servlet 线程的 {@link UserContext}，防止 Tomcat 异步线程交接期
     * {@code ThreadLocal} 残留。</p>
     *
     * @param request   对话请求体
     * @param visitorId 请求头 {@code X-Visitor-Id} 提供的匿名访客标识（可选）
     * @param response  Servlet 响应对象，用于显式声明 UTF-8 字符集避免中文事件流乱码
     * @return 异步推送事件流的 {@link SseEmitter}
     */
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@RequestBody AiChatRequest request,
                                 HttpServletRequest servletRequest,
                                 HttpServletResponse response) {
        try {
            response.setCharacterEncoding("UTF-8");
            // 在 Servlet 线程捕获 ThreadLocal 中的当前登录用户与访客会话归属，交由服务层在异步线程恢复并清理
            User currentUser = UserContext.get();
            String visitorId = servletRequest.getHeader("X-Visitor-Id");
            return aiAssistantService.chatStream(request, currentUser,
                    sessionOwner(servletRequest, true), visitorId);
        } finally {
            // 纵深防御：在返回 SseEmitter 交出 Servlet 线程前立即清理 UserContext，防止 Tomcat 异步线程交接期 ThreadLocal 残留
            UserContext.clear();
        }
    }

    /**
     * 兼容以匿名访客标识直接调用控制器重载的入口（非独立映射端点）。
     */
    public SseEmitter chatStream(AiChatRequest request, String visitorId, HttpServletResponse response) {
        try {
            response.setCharacterEncoding("UTF-8");
            User currentUser = UserContext.get();
            return aiAssistantService.chatStream(request, currentUser, visitorId);
        } finally {
            UserContext.clear();
        }
    }

    /**
     * 获取当前生效的外部大模型配置视图（严格脱敏，绝不返回明文 {@code apiKey}）。
     *
     * @return 脱敏配置视图与内置服务商预设列表
     */
    @GetMapping("/config")
    public Result<AiConfigResponse> getConfig() {
        requireAdmin();
        return Result.success(aiConfigService.getConfigView());
    }

    /**
     * 更新并持久化外部大模型配置（地址不变且未传新 {@code apiKey} 时保留现有已存 Key；
     * 更改地址时必须提供新地址对应的 Key，并立即失效模型缓存实现热更新）。
     *
     * @param request 配置更新请求体
     * @return 更新后的脱敏配置视图
     */
    @PutMapping("/config")
    public Result<AiConfigResponse> updateConfig(@RequestBody AiConfigUpdateRequest request) {
        requireAdmin();
        return Result.success(aiConfigService.updateConfig(request));
    }

    /**
     * 重置回 {@code application.yml} 默认模型配置（删除数据库覆盖记录并清空动态模型缓存）。
     *
     * @return 重置后的脱敏默认配置视图
     */
    @PostMapping("/config/reset")
    public Result<AiConfigResponse> resetConfig() {
        requireAdmin();
        return Result.success(aiConfigService.resetConfig());
    }

    /**
     * 测试外部大模型接口连通性与延迟（未传字段回退当前已生效配置）。
     *
     * @param request 可选临时待测配置；缺省时测试当前已保存配置
     * @return 连通性测试结果
     */
    @PostMapping("/config/test")
    public Result<AiConfigTestResponse> testConfig(@RequestBody(required = false) AiConfigUpdateRequest request) {
        requireAdmin();
        return Result.success(aiConfigService.testConnection(request));
    }

    /**
     * 清空指定会话的滑窗多轮对话记忆（严格校验会话 Owner 归属，跨归属访问返回 403）。
     *
     * @param sessionId 会话唯一标识
     * @return 空成功响应
     */
    @DeleteMapping("/sessions/{sessionId}")
    public Result<Void> clearSession(@PathVariable String sessionId, HttpServletRequest request) {
        aiAssistantService.clearSession(sessionId, sessionOwner(request, false));
        return Result.success();
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<Result<Void>> forbidden(ForbiddenException ex) {
        // SSE 端点声明 produces=text/event-stream，拒绝时强制输出 JSON 错误体保持统一契约
        return ResponseEntity.status(403).contentType(MediaType.APPLICATION_JSON)
                .body(Result.error(403, ex.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Void>> invalidRequestBody() {
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON)
                .body(Result.error(400, "请求体格式错误或字段类型不合法"));
    }

    private static void requireAdmin() {
        User user = UserContext.get();
        if (user == null || user.getId() == null) {
            throw new UnauthorizedException("请先登录");
        }
        if (!Integer.valueOf(1).equals(user.getRole())) {
            throw new ForbiddenException("仅管理员可管理 AI 配置");
        }
    }

    private static Owner sessionOwner(HttpServletRequest request, boolean createGuestSession) {
        Long userId = UserContext.getCurrentUserId();
        if (userId != null) {
            return new Owner(userId, null);
        }
        if (request.isRequestedSessionIdFromURL()) {
            throw new ForbiddenException("无权访问此 AI 会话");
        }
        HttpSession guestSession = request.getSession(createGuestSession);
        return guestSession != null ? new Owner(null, guestSession.getId()) : null;
    }

    /**
     * 两步确认生单接口（严格鉴权；复用订单服务校验与服务端算价并落库，返回 {@code order_receipt} 回执卡）。
     *
     * @param request 用户核对确认后的订单创建请求体
     * @return 包含真实订单号与回执卡片的 {@link AiActionConfirmResponse}
     * @throws UnauthorizedException 当当前请求未通过登录鉴权时抛出
     */
    @PostMapping("/actions/confirm-order")
    public Result<AiActionConfirmResponse> confirmOrder(@RequestBody OrderCreateRequest request) {
        Long userId = UserContext.getCurrentUserId();
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
        return Result.success(aiAssistantService.confirmOrder(request, userId));
    }

    /**
     * 两步确认提交咨询接口（严格鉴权；复用咨询服务校验与来源追踪规范并落库，返回 {@code inquiry_receipt} 回执卡）。
     *
     * @param request 用户核对确认后的咨询提交请求体
     * @return 包含真实咨询编号与回执卡片的 {@link AiActionConfirmResponse}
     * @throws UnauthorizedException 当当前请求未通过登录鉴权时抛出
     */
    @PostMapping("/actions/confirm-inquiry")
    public Result<AiActionConfirmResponse> confirmInquiry(@RequestBody InquiryCreateRequest request) {
        Long userId = UserContext.getCurrentUserId();
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
        return Result.success(aiAssistantService.confirmInquiry(request, userId));
    }
}
