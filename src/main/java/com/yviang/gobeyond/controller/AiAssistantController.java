package com.yviang.gobeyond.controller;

import com.yviang.gobeyond.ai.AiAssistantService;
import com.yviang.gobeyond.ai.AiConfigService;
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
import com.yviang.gobeyond.exception.UnauthorizedException;
import com.yviang.gobeyond.interceptor.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * GoBeyond Spring AI 智能旅行助理 REST 控制器
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiAssistantController {

    private final AiAssistantService aiAssistantService;
    private final AiConfigService aiConfigService;

    /**
     * 多轮智能对话（匿名可用；若携带有效 Bearer Token 自动绑定登录态）
     */
    @PostMapping("/chat")
    public Result<AiChatResponse> chat(@RequestBody AiChatRequest request) {
        return Result.success(aiAssistantService.chat(request));
    }

    /**
     * 多轮智能对话 SSE 流式接口（匿名可用；在 Servlet 线程捕获 UserContext 并透传至异步工作线程）
     */
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@RequestBody AiChatRequest request,
                                 jakarta.servlet.http.HttpServletResponse response) {
        response.setCharacterEncoding("UTF-8");
        User currentUser = UserContext.get();
        return aiAssistantService.chatStream(request, currentUser);
    }

    /**
     * 获取当前生效模型配置（脱敏，绝不返回明文 apiKey）
     */
    @GetMapping("/config")
    public Result<AiConfigResponse> getConfig() {
        return Result.success(aiConfigService.getConfigView());
    }

    /**
     * 更新并持久化外部模型配置（未传新 apiKey 时保留现有已存 Key）
     */
    @PutMapping("/config")
    public Result<AiConfigResponse> updateConfig(@RequestBody AiConfigUpdateRequest request) {
        return Result.success(aiConfigService.updateConfig(request));
    }

    /**
     * 重置回 application.yml 默认模型配置
     */
    @PostMapping("/config/reset")
    public Result<AiConfigResponse> resetConfig() {
        return Result.success(aiConfigService.resetConfig());
    }

    /**
     * 测试外部模型连通性
     */
    @PostMapping("/config/test")
    public Result<AiConfigTestResponse> testConfig(@RequestBody(required = false) AiConfigUpdateRequest request) {
        return Result.success(aiConfigService.testConnection(request));
    }

    /**
     * 清空指定会话的滑窗记忆
     */
    @DeleteMapping("/sessions/{sessionId}")
    public Result<Void> clearSession(@PathVariable String sessionId) {
        aiAssistantService.clearSession(sessionId);
        return Result.success();
    }

    /**
     * 两步确认生单（严格鉴权，未登录由 AuthInterceptor 拦截返回 401）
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
     * 两步确认提交咨询（严格鉴权，未登录由 AuthInterceptor 拦截返回 401）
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
