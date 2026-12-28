package com.yviang.gobeyond.ai;

import com.yviang.gobeyond.ai.AiSessionMemory.Conversation;
import com.yviang.gobeyond.ai.AiSessionMemory.Owner;
import com.yviang.gobeyond.ai.dto.AiActionConfirmResponse;
import com.yviang.gobeyond.ai.dto.AiCard;
import com.yviang.gobeyond.ai.dto.AiChatRequest;
import com.yviang.gobeyond.ai.dto.AiChatResponse;
import com.yviang.gobeyond.dto.InquiryCreateRequest;
import com.yviang.gobeyond.dto.InquiryCreateResponse;
import com.yviang.gobeyond.dto.OrderCreateRequest;
import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Order;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.BadRequestException;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.service.DestinationService;
import com.yviang.gobeyond.service.InquiryService;
import com.yviang.gobeyond.service.OrderService;
import com.yviang.gobeyond.service.TourService;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * GoBeyond Spring AI 智能旅行助理核心编排服务。
 *
 * <p><b>双引擎运行模式</b>：</p>
 * <ul>
 *   <li>已配置外部 API Key 时（{@code mode = "spring-ai"}）：通过 {@link DynamicChatClientFactory} 构建
 *       Spring AI {@link ChatClient}，结合滑窗历史记忆与 {@link AiTravelTools} 10 大 {@code @Tool} 完成工具编排；</li>
 *   <li>未配置外部 API Key 时（{@code mode = "local-fallback"}）：自动降级为本地数据库与混合推荐智能路由引擎，
 *       复用同一套工具与卡片契约，保障无外部依赖环境下的完整交互体验。</li>
 * </ul>
 *
 * <p><b>并发与 ThreadLocal 生命周期保障</b>：</p>
 * <ul>
 *   <li>同步对话（{@link #chat(AiChatRequest, String)}）在当前线程初始化并 {@code finally} 清理 {@link AiToolContext}；</li>
 *   <li>SSE 流式对话（{@link #chatStream(AiChatRequest, User, String)}）将 Servlet 线程捕获的 {@link User} 与
 *       {@code visitorId} 显式透传至守护线程池，通过 {@link AtomicBoolean} 防止超时回调与工作线程竞态重复关闭
 *       {@link SseEmitter}，并在 {@code finally} 中同时清理 {@link AiToolContext} 与 {@link UserContext}。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiAssistantService {

    /** 真实外部大模型 Function Calling 运行模式标识 */
    public static final String MODE_SPRING_AI = "spring-ai";

    /** 无外部 API Key 时的本地数据库与推荐引擎降级模式标识 */
    public static final String MODE_LOCAL_FALLBACK = "local-fallback";

    /** SSE 连接最长超时时间：120 秒 */
    private static final long SSE_TIMEOUT_MS = 120_000L;

    private static final String FALLBACK_FOOTER =
            "\n\n> 当前使用本地数据引擎，在右上角配置外部大模型 API Key 后即可开启 Spring AI 深度推理。";

    /**
     * 系统提示词：约束 10 大工具路由优先级、真实数据边界、防幻觉与去 AI 味编辑部口吻。
     */
    private static final String SYSTEM_PROMPT = """
            你是 GoBeyond（去远方）官方智能旅行助理，专业、克制、严谨。
            请严格遵守以下规则：
            1. 所有目的地、在售旅游线路、价格、行程天数、推荐依据与个人订单/咨询记录，必须通过工具查询真实数据库或推荐引擎，严禁编造不存在的线路、景点或价格。
            2. 当用户提出开放式推荐诉求（如“帮我推荐 / 适合我的 / 去哪玩好 / 猜我喜欢 / 合我口味”）时，优先调用 recommendPersonalizedTours；可根据用户表述传入目的地、最高预算、天数区间或主题标签。
            3. 当用户提出寻找“类似 / 差不多 / 同类型 / 替代 / 平替”线路的诉求时，优先调用 exploreSimilarTours。
            4. 当用户明确询问有哪些地方可去、目的地列表或标签概况时，调用 listDestinationsAndTags。
            5. 当用户按明确条件（目的地、关键词、预算或天数）精确筛选或对比多条线路时，调用 searchTours。
            6. 当用户询问某条具体线路的每日行程、亮点或费用包含/不含时，调用 getTourDetail。
            7. 当用户询问我的订单、我的咨询、我的记录时，调用 getMyRecords。
            8. 当用户表达下单、预订、报名意向时，先调用 draftOrder 生成确认草稿卡（两步生单，绝不宣称已下单），提醒用户在卡片中核对并确认。
            9. 当用户表达咨询、联系旅行顾问意向时，调用 draftInquiry 生成咨询草稿卡，提醒用户在卡片中核对并提交。
            10. 当用户要求“制定行程 / 规划几天怎么玩 / 生成定制行程单”时，调用 generateCustomItinerary 生成结构化定制行程与预算拆分卡片。
            11. 当用户要求“打包清单 / 装备清单 / 需要带什么 / 行前准备”时，调用 generatePackingChecklist 生成可勾选行前装备清单卡片。
            12. 推荐解释防幻觉与去 AI 味红线（必须严格执行）：
                - 正文解释推荐依据时，必须严格基于工具返回的真实 reasonText 与推荐策略说明，严禁虚构用户未产生的浏览、收藏、搜索或下单记录；
                - 若工具明确指出当前为冷启动或匿名态，必须如实说明是按当季时令与筛选条件挑选，绝不冒充已掌握个性化画像；
                - 绝不使用“算法匹配度 96%”“大数据洞察”“AI 猜你喜欢”“智能算法为您精准匹配”等生硬 AI 味或营销腔话术，保持自然、务实的旅行顾问表达。
            13. 输出格式规范：
                - 使用规范、克制的 GFM Markdown（合理使用二级/三级标题、加粗、短列表、表格、引用块）；
                - 严禁输出任何原始 HTML 标签（如 <div>、<br>、<span>、<table> 等）；
                - 对于已在结构化卡片中完整展示的冗长明细（如完整定制行程的逐日大段描述、装备清单的全部细项），正文只需做精炼总结、核心亮点与贴心提示，无需全文重复。
            """;

    private static final Pattern TOUR_ID_PATTERN = Pattern.compile("(?:线路|产品|编号|id|ID|#)\\s*(\\d+)");
    private static final Pattern PRICE_PATTERN = Pattern.compile("(\\d{3,6})\\s*(?:元|块|以内|以下|预算)");
    private static final Pattern BUDGET_PREFIX_PATTERN = Pattern.compile("预算\\s*(?:约|大概|在)?\\s*(\\d{3,6})");
    private static final Pattern DAYS_PATTERN = Pattern.compile("(\\d{1,2})\\s*(?:天|日)");
    private static final Pattern PEOPLE_PATTERN = Pattern.compile("(\\d{1,2})\\s*(?:个人|人|位|大)");
    private static final Pattern CHILD_PATTERN = Pattern.compile("(\\d{1,2})\\s*(?:个?(?:儿童|小孩|孩子|小))");
    private static final Pattern DATE_PATTERN = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})");

    private final AiConfigService aiConfigService;
    private final DynamicChatClientFactory dynamicChatClientFactory;
    private final AiTravelTools aiTravelTools;
    private final AiSessionMemory aiSessionMemory;
    private final DestinationService destinationService;
    private final TourService tourService;
    private final OrderService orderService;
    private final InquiryService inquiryService;

    private final AtomicInteger sseThreadSeq = new AtomicInteger(1);
    private final ExecutorService sseExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ai-sse-worker-" + sseThreadSeq.getAndIncrement());
        t.setDaemon(true);
        return t;
    });

    /**
     * 容器销毁时平滑关闭 SSE 异步工作线程池。
     */
    @PreDestroy
    public void shutdownExecutor() {
        sseExecutor.shutdown();
    }

    /**
     * 同步对话入口（无访客标识重载，保持向后兼容）。
     *
     * @param request 对话请求体
     * @return 对话响应体
     * @throws BadRequestException 当消息为空白串时抛出
     */
    public AiChatResponse chat(AiChatRequest request) {
        return chat(request, (String) null);
    }

    /**
     * 兼容以匿名访客标识直接调用服务层的同步对话入口。
     *
     * @param request   对话请求体（含 {@code sessionId} 与 {@code message}）
     * @param visitorId 请求头 {@code X-Visitor-Id} 透传的匿名访客标识（可选）
     * @return 对话响应体（含回复正文、工具轨迹、富卡片、动态追问与站内直达链接）
     */
    public AiChatResponse chat(AiChatRequest request, String visitorId) {
        return chat(request, ownerFor(visitorId), visitorId);
    }

    /**
     * 核心同步对话入口，按会话归属校验权限并自动分发至 Spring AI 或本地降级引擎，并在 {@code finally} 彻底清理工具上下文。
     *
     * @param request 对话请求体（含 {@code sessionId} 与 {@code message}）
     * @param owner   当前登录用户或 Servlet 匿名会话决定的会话归属
     * @return 对话响应体（含回复正文、工具轨迹、富卡片、动态追问与站内直达链接）
     * @throws BadRequestException 当请求对象为空或消息内容为空白串时抛出
     */
    public AiChatResponse chat(AiChatRequest request, Owner owner) {
        return chat(request, owner, null);
    }

    /**
     * 同步对话入口：同时透传会话归属与 {@code X-Visitor-Id} 匿名访客画像标识。
     */
    public AiChatResponse chat(AiChatRequest request, Owner owner, String visitorId) {
        String userMessage = messageText(request);
        if (userMessage.isEmpty()) {
            throw new BadRequestException("对话消息不能为空");
        }
        String sessionId = sessionId(request);
        Conversation conversation = aiSessionMemory.open(sessionId, owner);

        EffectiveAiConfig config = aiConfigService.getEffectiveConfig();

        AiToolContext.init(null, visitorId);
        try {
            if (!config.hasApiKey()) {
                return handleLocalFallback(sessionId, userMessage, conversation);
            }
            return handleSpringAiChat(sessionId, userMessage, conversation, config);
        } finally {
            // 无论成功或异常均必须释放 ThreadLocal，避免 Tomcat 线程复用引发上下文污染
            AiToolContext.clear();
        }
    }

    /**
     * SSE 流式对话入口（无访客标识重载，保持向后兼容）。
     *
     * @param request     对话请求体
     * @param currentUser Servlet 线程捕获的当前登录用户（匿名时为 {@code null}）
     * @return 异步事件流发射器
     */
    public SseEmitter chatStream(AiChatRequest request, User currentUser) {
        return chatStream(request, currentUser, (String) null);
    }

    /**
     * 兼容以匿名访客标识直接调用服务层的流式对话入口。
     *
     * @param request     对话请求体
     * @param currentUser Servlet 线程捕获的当前登录用户（匿名时为 {@code null}）
     * @param visitorId   请求头 {@code X-Visitor-Id} 透传的匿名访客标识（可选）
     * @return 异步事件流发射器
     */
    public SseEmitter chatStream(AiChatRequest request, User currentUser, String visitorId) {
        return chatStream(request, currentUser, ownerFor(visitorId), visitorId);
    }

    /**
     * SSE 流式对话入口：按会话归属校验权限。
     */
    public SseEmitter chatStream(AiChatRequest request, User currentUser, Owner owner) {
        return chatStream(request, currentUser, owner, null);
    }

    /**
     * 核心 SSE 流式对话入口。
     *
     * <ol>
     *   <li>在独立守护线程入口恢复 Servlet 线程捕获的 {@link UserContext}，并绑定 {@code visitorId} 与状态回调至 {@link AiToolContext}；</li>
     *   <li>按 {@code status -> delta -> done} 顺序推送事件（校验或执行失败时推送 {@code error}）；</li>
     *   <li>使用 {@link AtomicBoolean} 协调超时、断开与正常结束三个并发路径，严防重复调用 {@link SseEmitter#complete()}；</li>
     *   <li>在 {@code finally} 中强制清理 {@link AiToolContext} 与 {@link UserContext} 两个 {@link ThreadLocal}。</li>
     * </ol>
     *
     * @param request     对话请求体
     * @param currentUser Servlet 线程捕获的当前登录用户（匿名时为 {@code null}）
     * @param owner       当前登录用户或 Servlet 匿名会话决定的会话归属
     * @param visitorId   请求头 {@code X-Visitor-Id} 透传的匿名访客标识（可选）
     * @return 异步事件流发射器
     */
    public SseEmitter chatStream(AiChatRequest request, User currentUser, Owner owner, String visitorId) {
        String userMessage = messageText(request);
        String sessionId = userMessage.isEmpty() ? null : sessionId(request);
        Conversation conversation = sessionId != null ? aiSessionMemory.open(sessionId, owner) : null;
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        // 并发防重复关闭哨兵：onCompletion / onTimeout / onError / 异步工作线程共享此状态
        AtomicBoolean completed = new AtomicBoolean(false);
        emitter.onCompletion(() -> completed.set(true));
        emitter.onTimeout(() -> completeEmitter(emitter, completed));
        emitter.onError(err -> completed.set(true));

        sseExecutor.execute(() -> {
            // 跨线程恢复用户登录上下文，确保异步线程内的 @Tool 与推荐引擎读取到正确的 UserContext
            if (currentUser != null) {
                UserContext.set(currentUser);
            } else {
                UserContext.clear();
            }
            AiToolContext.init(step -> sendSseEvent(emitter, completed, "status", Map.of("step", step)), visitorId);

            EffectiveAiConfig config = null;
            try {
                if (conversation == null || userMessage.isEmpty()) {
                    sendSseEvent(emitter, completed, "error", Map.of("message", "对话消息不能为空"));
                    completeEmitter(emitter, completed);
                    return;
                }

                sendSseEvent(emitter, completed, "status", Map.of("step", "正在理解您的旅行需求..."));

                config = aiConfigService.getEffectiveConfig();
                AiChatResponse response = config.hasApiKey()
                        ? handleSpringAiChat(sessionId, userMessage, conversation, config)
                        : handleLocalFallback(sessionId, userMessage, conversation);

                // 伪流式平滑分片推送回复正文，最后下发包含卡片、追问与链接的完整 done 事件
                streamReplyDeltas(emitter, completed, response.getReply());
                sendSseEvent(emitter, completed, "done", response);
                completeEmitter(emitter, completed);
            } catch (Exception ex) {
                log.warn("SSE chat stream failed: {}", ex.getMessage());
                String safeMsg = sanitizeError(ex.getMessage(), config != null ? config.getApiKey() : null);
                sendSseEvent(emitter, completed, "error", Map.of("message", safeMsg));
                completeEmitter(emitter, completed);
            } finally {
                // 双 ThreadLocal 彻底清理，杜绝守护线程池复用造成登录态或访客态泄漏
                AiToolContext.clear();
                UserContext.clear();
            }
        });

        return emitter;
    }

    /**
     * 清空指定会话的滑窗历史记忆（仅允许会话归属者操作）。
     *
     * @param sessionId 会话唯一标识
     * @param owner     当前登录用户或 Servlet 匿名会话决定的会话归属
     */
    public void clearSession(String sessionId, Owner owner) {
        aiSessionMemory.clear(sessionId == null ? null : sessionId.trim(), owner);
    }

    private static String messageText(AiChatRequest request) {
        return request == null || request.getMessage() == null ? "" : request.getMessage().trim();
    }

    private static String sessionId(AiChatRequest request) {
        String supplied = request.getSessionId();
        return supplied == null || supplied.isBlank() ? UUID.randomUUID().toString() : supplied.trim();
    }

    /**
     * 根据当前登录态与匿名访客标识构造会话归属；登录用户仅以 userId 归属，匿名会话绑定访客标识。
     */
    private static Owner ownerFor(String visitorId) {
        Long userId = UserContext.getCurrentUserId();
        return userId != null ? new Owner(userId, null) : new Owner(null, visitorId);
    }

    /**
     * 两步确认生单：复用 {@link OrderService#createOrder} 执行真实校验、服务端算价并落库，返回带稳定 ID 的 {@code order_receipt} 卡片。
     *
     * @param request 订单创建请求体
     * @param userId  当前已鉴权登录用户 ID
     * @return 生单回执响应体
     */
    public AiActionConfirmResponse confirmOrder(OrderCreateRequest request, Long userId) {
        Order order = orderService.createOrder(request, userId);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", order.getId());
        payload.put("orderNo", order.getOrderNo());
        payload.put("tourId", order.getTourId());
        payload.put("tourTitle", order.getTourTitle());
        payload.put("tourImage", order.getTourImage());
        payload.put("departureDate", order.getDepartureDate() != null ? order.getDepartureDate().toString() : null);
        payload.put("returnDate", order.getReturnDate() != null ? order.getReturnDate().toString() : null);
        payload.put("duration", order.getDuration());
        payload.put("adultCount", order.getAdultCount());
        payload.put("childCount", order.getChildCount());
        payload.put("adultPrice", order.getAdultPrice());
        payload.put("childPrice", order.getChildPrice());
        payload.put("totalAmount", order.getTotalAmount());
        payload.put("payableAmount", order.getPayableAmount());
        payload.put("contactName", order.getContactName());
        payload.put("contactPhone", order.getContactPhone());
        payload.put("status", order.getStatus());
        payload.put("payStatus", order.getPayStatus());
        payload.put("createTime", order.getCreateTime() != null ? order.getCreateTime().toString() : null);

        AiCard card = AiCard.builder()
                .id(AiTravelTools.buildStableCardId("order-receipt", order.getOrderNo() != null ? order.getOrderNo() : order.getId()))
                .type("order_receipt")
                .title("订单创建成功回执")
                .payload(payload)
                .build();

        String reply = "已为您成功创建订单（订单号：" + order.getOrderNo() + "），线路《" + order.getTourTitle()
                + "》，应付金额 ¥" + order.getPayableAmount() + "。您可以随时在「我的订单」中查看或完成支付。";

        return AiActionConfirmResponse.builder()
                .reply(reply)
                .card(card)
                .build();
    }

    /**
     * 两步确认提交咨询：复用 {@link InquiryService#submitInquiry} 执行真实校验与来源追踪前缀规范化并落库，
     * 返回带稳定 ID 的 {@code inquiry_receipt} 卡片。
     *
     * @param request 咨询提交请求体
     * @param userId  当前已鉴权登录用户 ID
     * @return 咨询回执响应体
     */
    public AiActionConfirmResponse confirmInquiry(InquiryCreateRequest request, Long userId) {
        InquiryCreateResponse saved = inquiryService.submitInquiry(request, userId);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", saved.getId());
        payload.put("inquiryNo", saved.getInquiryNo());
        payload.put("type", saved.getType());
        payload.put("name", saved.getName());
        payload.put("phone", saved.getPhone());
        payload.put("email", saved.getEmail());
        payload.put("destination", saved.getDestination());
        payload.put("travelDate", saved.getTravelDate() != null ? saved.getTravelDate().toString() : null);
        payload.put("peopleCount", saved.getPeopleCount());
        payload.put("budget", saved.getBudget());
        payload.put("content", saved.getContent());
        payload.put("status", saved.getStatus());
        payload.put("createTime", saved.getCreateTime() != null ? saved.getCreateTime().toString() : null);
        payload.put("createdAt", saved.getCreatedAt() != null ? saved.getCreatedAt().toString() : null);

        AiCard card = AiCard.builder()
                .id(AiTravelTools.buildStableCardId("inquiry-receipt", saved.getInquiryNo() != null ? saved.getInquiryNo() : saved.getId()))
                .type("inquiry_receipt")
                .title("咨询提交成功回执")
                .payload(payload)
                .build();

        String reply = "您的旅行咨询已提交成功（咨询编号：" + saved.getInquiryNo()
                + "），专属旅行顾问将尽快通过 " + saved.getPhone() + " 与您联系。";

        return AiActionConfirmResponse.builder()
                .reply(reply)
                .card(card)
                .build();
    }

    /**
     * 执行真实 Spring AI {@link ChatClient} 对话与 10 大 {@code @Tool} Function Calling。
     */
    private AiChatResponse handleSpringAiChat(String sessionId, String userMessage, Conversation conversation,
                                              EffectiveAiConfig config) {
        List<Message> history = conversation.messages();
        try {
            ChatClient chatClient = dynamicChatClientFactory.getOrCreateChatClient(config);
            String reply = chatClient.prompt()
                    .system(SYSTEM_PROMPT)
                    .messages(history)
                    .user(userMessage)
                    .tools(aiTravelTools)
                    .call()
                    .content();

            if (reply == null || reply.isBlank()) {
                reply = "我已完成数据查询，请查看下方为您整理的卡片信息。";
            }
            conversation.appendTurn(userMessage, reply);

            List<AiCard> cards = AiToolContext.getCards();
            return AiChatResponse.builder()
                    .sessionId(sessionId)
                    .reply(reply)
                    .mode(MODE_SPRING_AI)
                    .model(config.getModel())
                    .toolSteps(AiToolContext.getSteps())
                    .cards(cards)
                    .followUps(buildFollowUps(cards, userMessage))
                    .pageLink(AiToolContext.getPageLink())
                    .build();
        } catch (Exception ex) {
            String safeErr = sanitizeError(ex.getMessage(), config.getApiKey());
            log.warn("Spring AI call failed (provider={}, model={}): {}", config.getProvider(), config.getModel(), safeErr);
            String reply = "外部大模型调用暂时失败（" + safeErr + "）。请检查右上角模型配置中的 API Key、Base URL 与网络连通性，或清空 API Key 切换回本地数据引擎。";
            List<AiCard> cards = AiToolContext.getCards();
            return AiChatResponse.builder()
                    .sessionId(sessionId)
                    .reply(reply)
                    .mode(MODE_SPRING_AI)
                    .model(config.getModel())
                    .toolSteps(AiToolContext.getSteps())
                    .cards(cards)
                    .followUps(buildFollowUps(cards, userMessage))
                    .pageLink(AiToolContext.getPageLink())
                    .build();
        }
    }

    /**
     * 无外部 API Key 时的本地数据库与混合推荐智能引擎（{@code mode = "local-fallback"}）。
     */
    private AiChatResponse handleLocalFallback(String sessionId, String userMessage, Conversation conversation) {
        String replyBody = routeLocalFallback(userMessage);
        String fullReply = replyBody + FALLBACK_FOOTER;

        conversation.appendTurn(userMessage, fullReply);

        List<AiCard> cards = AiToolContext.getCards();
        return AiChatResponse.builder()
                .sessionId(sessionId)
                .reply(fullReply)
                .mode(MODE_LOCAL_FALLBACK)
                .model("local-db-engine")
                .toolSteps(AiToolContext.getSteps())
                .cards(cards)
                .followUps(buildFollowUps(cards, userMessage))
                .pageLink(AiToolContext.getPageLink())
                .build();
    }

    /**
     * 本地降级引擎意图路由表（按高确定性业务动作 -> 推荐与相似探索 -> 条件筛选 -> 个性化兜底严格排序）：
     * <ol>
     *   <li>个人订单与咨询记录查询；</li>
     *   <li>行前装备/打包清单生成；</li>
     *   <li>下单/预订草稿（两步生单第一步）；</li>
     *   <li>明确咨询/联系顾问草稿（优先于行程规划，避免“定制行程，联系顾问”被误判）；</li>
     *   <li>定制行程单规划；</li>
     *   <li>泛“定制”意向回落咨询草稿；</li>
     *   <li>相似/平替线路探索（优先于线路详情，避免“和线路1类似的平替”误入详情查询）；</li>
     *   <li>具体线路详情与每日行程；</li>
     *   <li>多线路横向对比（优先于推荐路由，确保对比诉求不被推荐截胡）；</li>
     *   <li>明确询问全部目的地与标签列表；</li>
     *   <li>开放式个性化推荐（提取目的地/预算/天数/主题调用 {@code recommendPersonalizedTours}）；</li>
     *   <li>多条件精确搜索在售线路；</li>
     *   <li>默认兜底：调用 {@code recommendPersonalizedTours(limit=4)} 保持体验一致。</li>
     * </ol>
     *
     * @param msg 清洗后的用户自然语言输入
     * @return 本地引擎生成的 Markdown 回复正文
     */
    private String routeLocalFallback(String msg) {
        // 1. 个人订单与咨询记录
        if (containsAny(msg, "我的订单", "我的咨询", "我的记录", "查订单", "查咨询", "历史订单")) {
            aiTravelTools.getMyRecords();
            if (AiToolContext.getCards().stream().anyMatch(c -> "auth_required".equals(c.getType()))) {
                return "您当前尚未登录，请先点击下方登录按钮，登录后即可查看您的真实订单与咨询记录。";
            }
            return "已为您查询到当前账号下的真实订单与咨询记录，详情请查看下方卡片。";
        }

        // 2. 行前装备/打包清单 -> generatePackingChecklist
        if (containsAny(msg, "打包清单", "装备清单", "行李清单", "行前清单", "带什么", "准备什么", "需要带哪些", "必带装备")) {
            String destName = extractDestinationName(msg);
            Integer days = extractCount(DAYS_PATTERN, msg);
            String season = extractSeason(msg);
            aiTravelTools.generatePackingChecklist(destName, days, season);
            return "### 行前装备清单已生成\n\n已结合目的地气候特征为您整理好**可勾选行前打包清单**（含必带标识与分类建议），请直接在下方卡片中逐项勾选核对。";
        }

        // 3. 下单/预订/报名 -> 生成订单草稿卡
        if (containsAny(msg, "下单", "预订", "预定", "报名", "订购", "买这个")) {
            Long tourId = extractTourId(msg);
            if (tourId == null) {
                Tour matched = findFirstRelevantTour(msg);
                if (matched != null) {
                    tourId = matched.getId();
                }
            }
            if (tourId == null) {
                List<Tour> hot = tourService.getHotTours(3);
                if (hot != null && !hot.isEmpty()) {
                    tourId = hot.get(0).getId();
                }
            }
            if (tourId != null) {
                String date = extractDate(msg);
                Integer adults = extractCount(PEOPLE_PATTERN, msg);
                Integer children = extractCount(CHILD_PATTERN, msg);
                return aiTravelTools.draftOrder(tourId, date, adults, children, null, null, null);
            }
            return "当前暂无可预订的在售线路，请稍后再试。";
        }

        // 4. 明确咨询/联系顾问 -> 生成咨询草稿卡（优先于行程规划，确保“定制行程，联系顾问”仍触发咨询草稿）
        if (containsAny(msg, "咨询", "联系顾问", "客服", "私人定制", "团建", "发起定制")) {
            Long tourId = extractTourId(msg);
            String destName = extractDestinationName(msg);
            String date = extractDate(msg);
            Integer people = extractCount(PEOPLE_PATTERN, msg);
            BigDecimal maxPrice = extractMaxPrice(msg);
            String budget = maxPrice != null ? ("预算约 " + maxPrice.stripTrailingZeros().toPlainString() + " 元") : null;
            return aiTravelTools.draftInquiry(tourId, destName, tourId != null ? "product" : "custom",
                    null, null, date, people, budget, msg);
        }

        // 5. 定制行程单/规划几天怎么玩 -> generateCustomItinerary
        if (containsAny(msg, "定制行程", "制定行程", "行程单", "规划行程", "行程规划", "怎么玩", "帮我规划", "日游攻略", "自由行攻略")) {
            String destName = extractDestinationName(msg);
            Integer days = extractCount(DAYS_PATTERN, msg);
            BigDecimal budget = extractMaxPrice(msg);
            Integer travelers = extractCount(PEOPLE_PATTERN, msg);
            String preference = extractPreference(msg);
            aiTravelTools.generateCustomItinerary(destName, days, budget, travelers, preference);
            return "### 定制行程方案已生成\n\n已结合平台真实目的地与在售线路数据为您规划好**逐日行程与预算拆分**，详细安排请查看下方行程单卡片。";
        }

        // 6. 仅提“定制”且非行程规划 -> 生成咨询草稿卡
        if (containsAny(msg, "定制")) {
            Long tourId = extractTourId(msg);
            String destName = extractDestinationName(msg);
            String date = extractDate(msg);
            Integer people = extractCount(PEOPLE_PATTERN, msg);
            BigDecimal maxPrice = extractMaxPrice(msg);
            String budget = maxPrice != null ? ("预算约 " + maxPrice.stripTrailingZeros().toPlainString() + " 元") : null;
            return aiTravelTools.draftInquiry(tourId, destName, tourId != null ? "product" : "custom",
                    null, null, date, people, budget, msg);
        }

        // 7. 相似/平替线路探索（优先于线路详情，确保“和线路1类似的平替”准确进入相似推荐）
        Long explicitTourId = extractTourId(msg);
        if (containsAny(msg, "类似", "差不多", "同类型", "替代", "平替")) {
            String targetRef = extractSimilarReference(msg);
            return aiTravelTools.exploreSimilarTours(explicitTourId, targetRef, 3);
        }

        // 8. 具体线路详情/行程
        if (explicitTourId != null || containsAny(msg, "行程安排", "每日行程", "线路详情", "费用包含")) {
            Long targetId = explicitTourId;
            if (targetId == null) {
                Tour matched = findFirstRelevantTour(msg);
                if (matched != null) {
                    targetId = matched.getId();
                }
            }
            if (targetId != null) {
                return aiTravelTools.getTourDetail(targetId);
            }
        }

        // 9. 多线路对比（优先于推荐路由，命中对比意图或同时提及两个及以上目的地）
        List<String> mentionedDests = matchMentionedDestinations(msg);
        boolean hasCompareIntent = containsAny(msg, "对比", "比较", "哪个好", "选哪个", "PK", "pk") || mentionedDests.size() >= 2;
        if (hasCompareIntent) {
            AiToolContext.notifyStatus("正在检索并对比在售线路...");
            List<Tour> candidates = new ArrayList<>();
            if (mentionedDests.size() >= 2) {
                for (String dest : mentionedDests) {
                    List<Tour> found = aiTravelTools.queryMatchingTours(null, dest, null, null, null);
                    if (!found.isEmpty()) {
                        candidates.add(found.get(0));
                    }
                }
            }
            if (candidates.size() < 2) {
                List<Tour> hot = tourService.getHotTours(4);
                if (hot != null) {
                    for (Tour t : hot) {
                        if (candidates.stream().noneMatch(c -> c.getId().equals(t.getId()))) {
                            candidates.add(t);
                        }
                        if (candidates.size() >= 3) {
                            break;
                        }
                    }
                }
            }
            AiToolContext.addStep("检索并对比 " + candidates.size() + " 条在售线路");
            aiTravelTools.addTourCompareCard(candidates, "热门线路横向对比");
            aiTravelTools.recordTourSearchPageLink(null, null, null, null, null);
            return "已为您整理 **" + candidates.size() + " 条真实在售线路**的横向对比（价格、时长、评分、亮点），请查看下方对比卡片。";
        }

        // 10. 显式查询全部目的地与标签列表
        if (containsAny(msg, "有哪些目的地", "有哪些地方", "目的地列表", "都有哪")) {
            String summary = aiTravelTools.listDestinationsAndTags();
            List<Tour> hot = tourService.getHotTours(4);
            if (hot != null && !hot.isEmpty()) {
                aiTravelTools.addTourListCard(hot, "热门在售线路推荐");
            }
            return summary;
        }

        // 11. 个性化/开放式推荐路由（提取目的地、预算、天数与主题参数调用混合推荐引擎）
        if (containsAny(msg, "推荐", "猜我喜欢", "适合我", "去哪玩", "去哪里玩", "合我口味")) {
            String destName = mentionedDests.isEmpty() ? extractDestinationName(msg) : mentionedDests.get(0);
            BigDecimal maxPrice = extractMaxPrice(msg);
            Integer days = extractCount(DAYS_PATTERN, msg);
            Integer minDays = days != null ? Math.max(1, days - 1) : null;
            Integer maxDays = days != null ? days + 1 : null;
            String theme = extractRecommendationTheme(msg);
            return aiTravelTools.recommendPersonalizedTours(destName, maxPrice, minDays, maxDays, theme, 4);
        }

        // 12. 通用按目的地/预算/天数/关键词条件搜索线路
        String destName = mentionedDests.isEmpty() ? null : mentionedDests.get(0);
        BigDecimal maxPrice = extractMaxPrice(msg);
        Integer days = extractCount(DAYS_PATTERN, msg);
        Integer minDays = days != null ? Math.max(1, days - 1) : null;
        Integer maxDays = days != null ? days + 1 : null;
        String keyword = (destName == null && maxPrice == null && days == null) ? extractSearchKeyword(msg) : null;

        if (destName != null || maxPrice != null || days != null || keyword != null) {
            AiToolContext.notifyStatus("正在检索在售线路...");
            List<Tour> matchedTours = aiTravelTools.queryMatchingTours(keyword, destName, maxPrice, minDays, maxDays);
            if (!matchedTours.isEmpty()) {
                AiToolContext.addStep("按条件检索在售线路（命中 " + matchedTours.size() + " 条）");
                aiTravelTools.addTourListCard(matchedTours, destName != null ? (destName + "精选在售线路") : "为您匹配的在售旅游线路");
                aiTravelTools.recordTourSearchPageLink(keyword, destName, maxPrice, minDays, maxDays);
                return "为您找到 **" + matchedTours.size() + " 条真实在售旅游线路**，您可以点击卡片查看详情、对比或直接生成下单草稿。";
            }
        }

        // 13. 默认兜底：统一调用混合推荐引擎（limit=4），保证无 API Key 模式下与真实推荐链路一致
        String fallbackRec = aiTravelTools.recommendPersonalizedTours(null, null, null, null, null, 4);
        if (!AiToolContext.getCards().isEmpty()) {
            return fallbackRec;
        }
        aiTravelTools.listDestinationsAndTags();
        return "您好！我是 **GoBeyond 智能旅行助理**。您可以告诉我意向目的地、预算（如 5000 以内）或出行天数，也可以让我按您的偏好挑选线路、生成**定制行程单**或**行前装备清单**。";
    }

    /**
     * 零耗时规则生成 3 条精准、克制的下一步快捷追问。
     *
     * <p>推荐场景下结合 {@link AiToolContext#getRecommendationMeta()} 与当前 {@code tour_list} 卡片真实结果，
     * 动态生成对比前两条、按预算/天数再筛、找某条线路类似平替，以及面向未登录或未设偏好用户的温和引导，
     * 严禁出现营销腔或 AI 味措辞。</p>
     *
     * @param cards       本轮产出的结构化卡片集合
     * @param userMessage 本轮用户输入消息
     * @return 固定 3 条可直接点击发送的快捷追问列表
     */
    private List<String> buildFollowUps(List<AiCard> cards, String userMessage) {
        AiToolContext.RecommendationMeta recMeta = AiToolContext.getRecommendationMeta();
        if (recMeta != null) {
            AiCard tourListCard = findFirstCardByType(cards, "tour_list");
            if (tourListCard != null && tourListCard.getItems() != null && !tourListCard.getItems().isEmpty()) {
                return buildRecommendationFollowUps(tourListCard.getItems(), recMeta);
            }
        }

        if (cards != null && !cards.isEmpty()) {
            for (AiCard card : cards) {
                if (card == null || card.getType() == null) {
                    continue;
                }
                switch (card.getType()) {
                    case "custom_itinerary" -> {
                        return List.of(
                                "帮我生成行前装备清单",
                                "按这个方案发起定制咨询",
                                "推荐相关的在售精选线路"
                        );
                    }
                    case "packing_checklist" -> {
                        return List.of(
                                "帮我规划一份详细行程",
                                "推荐该目的地的热门线路",
                                "查看我的订单和咨询"
                        );
                    }
                    case "tour_list", "tour_compare" -> {
                        return List.of(
                                "帮我生成一份定制行程单",
                                "去这里需要带哪些装备清单",
                                "帮我预订第一条线路"
                        );
                    }
                    case "order_draft" -> {
                        return List.of(
                                "帮我生成行前装备清单",
                                "查看该线路的每日行程详情",
                                "对比其他热门在售线路"
                        );
                    }
                    case "inquiry_draft" -> {
                        return List.of(
                                "先帮我规划一份定制行程单",
                                "去这里需要带哪些装备清单",
                                "推荐相关的在售精选线路"
                        );
                    }
                    case "my_records" -> {
                        return List.of(
                                "推荐近期适合我的线路",
                                "帮我规划一份 5 天定制行程单",
                                "帮我生成行前装备清单"
                        );
                    }
                    case "auth_required" -> {
                        return List.of(
                                "先按当季帮我推荐几条线路",
                                "帮我规划一份川西 5 日行程",
                                "去三亚需要带哪些装备清单"
                        );
                    }
                    default -> {
                        // continue checking
                    }
                }
            }
        }
        return List.of(
                "最近去哪玩比较合适，帮我推荐几条线路",
                "帮我规划一份 5 天定制行程单",
                "去川西需要带哪些装备清单"
        );
    }

    /**
     * 推荐场景专用动态追问生成器：严格基于真实返回线路与用户登录/偏好状态产出 3 条务实追问。
     */
    private List<String> buildRecommendationFollowUps(List<Map<String, Object>> items, AiToolContext.RecommendationMeta meta) {
        LinkedHashSet<String> followUps = new LinkedHashSet<>();

        String firstTitle = extractShortTourTitle(items.get(0));
        Long firstId = extractTourIdFromCardItem(items.get(0));
        int suggestedBudget = computeSuggestedBudgetCap(items, meta.maxPrice());

        // 1. 优先提供「对比前两条线路」或「查看首条线路详情」
        if (items.size() >= 2) {
            followUps.add("对比前两条线路的价格和行程安排");
        } else if (firstTitle != null) {
            followUps.add("查看「" + firstTitle + "」的每日行程详情");
        }

        // 2. 提供「按预算/天数再筛」务实追问
        if (meta.maxPrice() == null && suggestedBudget > 0) {
            followUps.add("把预算控制在 " + suggestedBudget + " 元以内重新推荐");
        } else {
            followUps.add("看看 4 天以内的短途线路推荐");
        }

        // 3. 结合登录/偏好状态决定第 3 条：未登录或未设偏好给 1 条温和务实引导，否则给平替/行程动作
        if (!meta.authenticated()) {
            followUps.add("我偏爱轻松纯玩，先按这个条件重新推荐（登录后可自动记住偏好）");
        } else if (!meta.hasExplicitPreferences()) {
            followUps.add("我偏好纯玩休闲，按这个口味帮我重新推荐");
        } else if ("personalized".equals(meta.scene()) && firstTitle != null) {
            followUps.add("找和「" + firstTitle + "」风格类似的平替线路");
        } else if (firstId != null) {
            followUps.add("查看线路" + firstId + "的每日行程和费用说明");
        }

        // 兜底补齐至恰好 3 条
        if (followUps.size() < 3 && firstTitle != null && !"similar".equals(meta.scene())) {
            followUps.add("找和「" + firstTitle + "」风格类似的平替线路");
        }
        if (followUps.size() < 3 && firstTitle != null) {
            followUps.add("帮我预订「" + firstTitle + "」");
        }
        if (followUps.size() < 3) {
            followUps.add("帮我生成一份 5 天定制行程单");
        }

        return followUps.stream().limit(3).toList();
    }

    private AiCard findFirstCardByType(List<AiCard> cards, String type) {
        if (cards == null) {
            return null;
        }
        for (AiCard card : cards) {
            if (card != null && type.equals(card.getType())) {
                return card;
            }
        }
        return null;
    }

    private String extractShortTourTitle(Map<String, Object> item) {
        if (item == null || item.get("title") == null) {
            return null;
        }
        String title = String.valueOf(item.get("title")).trim();
        if (title.isEmpty()) {
            return null;
        }
        return title.length() <= 14 ? title : title.substring(0, 14);
    }

    private Long extractTourIdFromCardItem(Map<String, Object> item) {
        if (item == null || item.get("id") == null) {
            return null;
        }
        Object raw = item.get("id");
        if (raw instanceof Number num) {
            return num.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(raw));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * 基于本轮返回线路的真实售价推算一个务实的收紧预算档位（取 500 元整数倍）。
     */
    private int computeSuggestedBudgetCap(List<Map<String, Object>> items, BigDecimal currentMaxPrice) {
        if (currentMaxPrice != null) {
            return 0;
        }
        double maxFound = 0.0;
        for (Map<String, Object> item : items) {
            Object priceObj = item.get("price");
            if (priceObj instanceof Number num) {
                maxFound = Math.max(maxFound, num.doubleValue());
            } else if (priceObj != null) {
                try {
                    maxFound = Math.max(maxFound, Double.parseDouble(String.valueOf(priceObj)));
                } catch (NumberFormatException ignored) {
                    // ignore
                }
            }
        }
        if (maxFound <= 1500.0) {
            return 0;
        }
        // 按最高价下调约 15%~20% 并向下取整到 500 元档位，生成自然可执行的预算筛选建议
        int target = ((int) Math.floor((maxFound * 0.85) / 500.0)) * 500;
        return Math.max(1500, target);
    }

    /**
     * SSE 伪流式分片输出回复正文：按标点自然断句，每片间隔 8ms 模拟平滑打字机效果，检测到连接中断立即早停。
     */
    private void streamReplyDeltas(SseEmitter emitter, AtomicBoolean completed, String reply) {
        if (reply == null || reply.isEmpty() || completed.get()) {
            return;
        }
        List<String> chunks = splitReplyIntoChunks(reply, 18);
        for (int i = 0; i < chunks.size(); i++) {
            if (completed.get()) {
                return;
            }
            sendSseEvent(emitter, completed, "delta", Map.of("text", chunks.get(i)));
            if (i + 1 < chunks.size()) {
                try {
                    Thread.sleep(8L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    /**
     * 将回复正文按目标字符数切分为伪流式片段，优先在中英文标点、空格或换行处自然断开以减少半句抖动。
     */
    private List<String> splitReplyIntoChunks(String text, int targetSize) {
        List<String> chunks = new ArrayList<>();
        int len = text.length();
        int start = 0;
        while (start < len) {
            int end = Math.min(start + targetSize, len);
            if (end < len) {
                for (int i = end; i > start + targetSize / 2; i--) {
                    char ch = text.charAt(i - 1);
                    if (ch == '。' || ch == '！' || ch == '？' || ch == '，' || ch == '\n' || ch == ' ') {
                        end = i;
                        break;
                    }
                }
            }
            chunks.add(text.substring(start, end));
            start = end;
        }
        return chunks;
    }

    /**
     * 线程安全发送单个 SSE 事件；若客户端已断开导致写入异常，立即置位 {@code completed} 阻止后续冗余推送。
     */
    private void sendSseEvent(SseEmitter emitter, AtomicBoolean completed, String eventName, Object payload) {
        if (completed.get()) {
            return;
        }
        try {
            emitter.send(SseEmitter.event()
                    .name(eventName)
                    .data(payload, MediaType.APPLICATION_JSON));
        } catch (Exception ex) {
            completed.set(true);
            log.debug("SSE send skipped/failed for event {}: {}", eventName, ex.getMessage());
        }
    }

    /**
     * 基于 {@link AtomicBoolean#compareAndSet(boolean, boolean)} 执行幂等关闭，防止超时回调与工作线程并发重复 complete。
     */
    private void completeEmitter(SseEmitter emitter, AtomicBoolean completed) {
        if (completed.compareAndSet(false, true)) {
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // ignore
            }
        }
    }

    /**
     * 为相似线路探索提取基准引用（优先匹配消息中提及的真实线路标题，其次匹配目的地名或关键词）。
     */
    private String extractSimilarReference(String msg) {
        List<Tour> activeTours = tourService.getAllActive();
        if (activeTours != null) {
            for (Tour t : activeTours) {
                if (t != null && t.getTitle() != null && !t.getTitle().isBlank() && msg.contains(t.getTitle())) {
                    return t.getTitle();
                }
            }
        }
        String destName = extractDestinationName(msg);
        if (destName != null) {
            return destName;
        }
        return extractRecommendationTheme(msg);
    }

    private String extractDestinationName(String msg) {
        List<String> matched = matchMentionedDestinations(msg);
        if (!matched.isEmpty()) {
            return matched.get(0);
        }
        String[] knownPlaces = {"川西", "西藏", "拉萨", "三亚", "九寨沟", "张家界", "桂林", "丽江", "大理", "江南", "喀纳斯", "新疆", "杭州", "苏州", "成都", "重庆", "厦门", "青海"};
        for (String place : knownPlaces) {
            if (msg.contains(place)) {
                return place;
            }
        }
        return null;
    }

    private String extractSeason(String msg) {
        if (containsAny(msg, "春季", "春天", "三月", "四月", "五月", "3月", "4月", "5月")) return "春季";
        if (containsAny(msg, "夏季", "夏天", "暑期", "暑假", "六月", "七月", "八月", "6月", "7月", "8月")) return "夏季";
        if (containsAny(msg, "秋季", "秋天", "金秋", "国庆", "九月", "十月", "十一月", "9月", "10月", "11月")) return "秋季";
        if (containsAny(msg, "冬季", "冬天", "寒假", "春节", "十二月", "一月", "二月", "12月", "1月", "2月")) return "冬季";
        return null;
    }

    private String extractPreference(String msg) {
        String[] prefs = {"亲子", "摄影", "徒步", "蜜月", "休闲", "美食", "人文", "避暑", "赏秋", "自驾", "纯玩"};
        for (String pref : prefs) {
            if (msg.contains(pref)) {
                return pref;
            }
        }
        return null;
    }

    /**
     * 提取用户自然语言中的多主题/玩法标签（最多拼接 2 个），透传至推荐引擎的会话级偏好过滤。
     */
    private String extractRecommendationTheme(String msg) {
        String[] themes = {"纯玩团", "纯玩", "亲子游", "亲子", "轻徒步", "徒步", "摄影", "蜜月", "海岛", "海滩", "雪山", "高原", "古镇", "古城", "湖泊", "休闲", "美食", "人文", "避暑", "赏秋", "自驾", "深度"};
        List<String> matched = new ArrayList<>();
        for (String theme : themes) {
            if (msg.contains(theme) && matched.stream().noneMatch(existing -> existing.contains(theme) || theme.contains(existing))) {
                matched.add(theme);
                if (matched.size() >= 2) {
                    break;
                }
            }
        }
        return matched.isEmpty() ? null : String.join("、", matched);
    }

    private List<String> matchMentionedDestinations(String msg) {
        List<String> matched = new ArrayList<>();
        List<Destination> all = destinationService.getAllActive();
        if (all == null) {
            return matched;
        }
        for (Destination d : all) {
            if (d.getName() != null && !d.getName().isBlank() && msg.contains(d.getName())) {
                matched.add(d.getName());
            }
        }
        return matched;
    }

    private Tour findFirstRelevantTour(String msg) {
        List<String> dests = matchMentionedDestinations(msg);
        if (!dests.isEmpty()) {
            List<Tour> found = aiTravelTools.queryMatchingTours(null, dests.get(0), null, null, null);
            if (!found.isEmpty()) {
                return found.get(0);
            }
        }
        List<Tour> all = tourService.getAllActive();
        if (all != null) {
            for (Tour t : all) {
                if (t.getTitle() != null && msg.contains(t.getTitle())) {
                    return t;
                }
            }
        }
        return null;
    }

    private Long extractTourId(String msg) {
        Matcher m = TOUR_ID_PATTERN.matcher(msg);
        if (m.find()) {
            try {
                return Long.parseLong(m.group(1));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private BigDecimal extractMaxPrice(String msg) {
        Matcher m = PRICE_PATTERN.matcher(msg);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        Matcher m2 = BUDGET_PREFIX_PATTERN.matcher(msg);
        if (m2.find()) {
            try {
                return new BigDecimal(m2.group(1));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private Integer extractCount(Pattern pattern, String msg) {
        Matcher m = pattern.matcher(msg);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private String extractDate(String msg) {
        Matcher m = DATE_PATTERN.matcher(msg);
        return m.find() ? m.group(1) : null;
    }

    private String extractSearchKeyword(String msg) {
        if (containsAny(msg, "你好", "您好", "哈喽", "嗨", "在吗", "谢谢", "感谢", "随便")) {
            return null;
        }
        String[] themeKeywords = {"亲子", "徒步", "摄影", "蜜月", "纯玩", "自由行", "跟团", "海滩", "海岛", "雪山", "古镇", "古城", "湖泊", "深度", "川西", "三亚", "九寨沟", "张家界", "桂林", "丽江", "西藏"};
        for (String kw : themeKeywords) {
            if (msg.contains(kw)) {
                return kw;
            }
        }
        return msg.length() <= 12 ? msg : null;
    }

    private boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 脱敏异常信息中的明文 API Key 并截断长度，防止敏感密钥通过同步或 SSE error 事件外泄。
     */
    private String sanitizeError(String raw, String apiKey) {
        if (raw == null || raw.isBlank()) {
            return "请检查模型配置或网络状态";
        }
        String sanitized = raw;
        if (apiKey != null && !apiKey.isEmpty()) {
            sanitized = sanitized.replace(apiKey, "***");
        }
        return sanitized.length() > 160 ? sanitized.substring(0, 160) + "..." : sanitized;
    }
}
