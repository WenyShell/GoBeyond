package com.yviang.gobeyond.ai;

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
 * GoBeyond Spring AI 智能旅行助理核心编排服务：
 * - 已配置外部 API Key 时：走真实 Spring AI ChatClient + 8 大 @Tool Function Calling（mode = "spring-ai"）
 * - 未配置外部 API Key 时：自动降级为本地数据库智能引擎（mode = "local-fallback"），同样调用真实数据库并产出结构化交互卡片
 * - 支持同步对话（POST /api/ai/chat）与 SSE 流式对话（POST /api/ai/chat/stream）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiAssistantService {

    public static final String MODE_SPRING_AI = "spring-ai";
    public static final String MODE_LOCAL_FALLBACK = "local-fallback";
    private static final long SSE_TIMEOUT_MS = 120_000L;

    private static final String FALLBACK_FOOTER =
            "\n\n> 当前使用本地数据引擎，在右上角配置外部大模型 API Key 后即可开启 Spring AI 深度推理。";

    private static final String SYSTEM_PROMPT = """
            你是 GoBeyond（去远方）官方智能旅行助理，专业、热情、严谨。
            请严格遵守以下规则：
            1. 所有目的地、在售旅游线路、价格、行程天数与个人订单/咨询记录，必须通过工具查询真实数据库，严禁编造不存在的线路、景点或价格。
            2. 当用户询问有哪些地方可去、推荐目的地或标签时，调用 listDestinationsAndTags。
            3. 当用户按目的地、关键词、预算或天数找线路，或要求对比线路时，调用 searchTours。
            4. 当用户询问某条具体线路的每日行程、亮点或费用包含/不含时，调用 getTourDetail。
            5. 当用户询问我的订单、我的咨询、我的记录时，调用 getMyRecords。
            6. 当用户表达下单、预订、报名意向时，先调用 draftOrder 生成确认草稿卡（两步生单，绝不宣称已下单），提醒用户在卡片中核对并确认。
            7. 当用户表达咨询、联系旅行顾问意向时，调用 draftInquiry 生成咨询草稿卡，提醒用户在卡片中核对并提交。
            8. 当用户要求“制定行程 / 规划几天怎么玩 / 生成定制行程单”时，调用 generateCustomItinerary 生成结构化定制行程与预算拆分卡片。
            9. 当用户要求“打包清单 / 装备清单 / 需要带什么 / 行前准备”时，调用 generatePackingChecklist 生成可勾选行前装备清单卡片。
            10. 输出格式规范：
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

    @PreDestroy
    public void shutdownExecutor() {
        sseExecutor.shutdown();
    }

    /**
     * 核心对话入口
     */
    public AiChatResponse chat(AiChatRequest request) {
        if (request == null || request.getMessage() == null || request.getMessage().trim().isEmpty()) {
            throw new BadRequestException("对话消息不能为空");
        }
        String userMessage = request.getMessage().trim();
        String sessionId = (request.getSessionId() != null && !request.getSessionId().trim().isEmpty())
                ? request.getSessionId().trim()
                : UUID.randomUUID().toString();

        EffectiveAiConfig config = aiConfigService.getEffectiveConfig();

        AiToolContext.init();
        try {
            if (!config.hasApiKey()) {
                return handleLocalFallback(sessionId, userMessage, config);
            }
            return handleSpringAiChat(sessionId, userMessage, config);
        } finally {
            AiToolContext.clear();
        }
    }

    /**
     * 核心 SSE 流式对话入口：
     * 1. 在异步线程入口恢复 Servlet 线程捕获的 UserContext，finally 中彻底清理 UserContext 与 AiToolContext；
     * 2. 依次推送 status -> delta -> done（异常时推送 error 并安全 complete）。
     */
    public SseEmitter chatStream(AiChatRequest request, User currentUser) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        AtomicBoolean completed = new AtomicBoolean(false);
        emitter.onCompletion(() -> completed.set(true));
        emitter.onTimeout(() -> {
            completed.set(true);
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // ignore
            }
        });
        emitter.onError(err -> completed.set(true));

        sseExecutor.execute(() -> {
            if (currentUser != null) {
                UserContext.set(currentUser);
            } else {
                UserContext.clear();
            }
            AiToolContext.init(step -> sendSseEvent(emitter, completed, "status", Map.of("step", step)));

            EffectiveAiConfig config = null;
            try {
                if (request == null || request.getMessage() == null || request.getMessage().trim().isEmpty()) {
                    sendSseEvent(emitter, completed, "error", Map.of("message", "对话消息不能为空"));
                    completeEmitter(emitter, completed);
                    return;
                }

                String userMessage = request.getMessage().trim();
                String sessionId = (request.getSessionId() != null && !request.getSessionId().trim().isEmpty())
                        ? request.getSessionId().trim()
                        : UUID.randomUUID().toString();

                sendSseEvent(emitter, completed, "status", Map.of("step", "正在理解您的旅行需求..."));

                config = aiConfigService.getEffectiveConfig();
                AiChatResponse response = config.hasApiKey()
                        ? handleSpringAiChat(sessionId, userMessage, config)
                        : handleLocalFallback(sessionId, userMessage, config);

                streamReplyDeltas(emitter, completed, response.getReply());
                sendSseEvent(emitter, completed, "done", response);
                completeEmitter(emitter, completed);
            } catch (Exception ex) {
                log.warn("SSE chat stream failed: {}", ex.getMessage());
                String safeMsg = sanitizeError(ex.getMessage(), config != null ? config.getApiKey() : null);
                sendSseEvent(emitter, completed, "error", Map.of("message", safeMsg));
                completeEmitter(emitter, completed);
            } finally {
                AiToolContext.clear();
                UserContext.clear();
            }
        });

        return emitter;
    }

    /**
     * 清空指定会话的滑窗记忆
     */
    public void clearSession(String sessionId) {
        aiSessionMemory.clear(sessionId);
    }

    /**
     * 两步确认生单：复用 OrderService 真实校验、服务端算价并落库，返回 order_receipt 卡片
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
     * 两步确认提交咨询：复用 InquiryService 真实校验与来源前缀规范化并落库，返回 inquiry_receipt 卡片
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
     * 真实 Spring AI ChatClient + 8 大 @Tool Function Calling
     */
    private AiChatResponse handleSpringAiChat(String sessionId, String userMessage, EffectiveAiConfig config) {
        List<Message> history = aiSessionMemory.getSpringAiMessages(sessionId);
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
            aiSessionMemory.appendUserMessage(sessionId, userMessage);
            aiSessionMemory.appendAssistantMessage(sessionId, reply);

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
            log.warn("Spring AI call failed (provider={}, model={}): {}", config.getProvider(), config.getModel(), ex.getMessage());
            String safeErr = sanitizeError(ex.getMessage(), config.getApiKey());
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
     * 无外部 API Key 时的本地数据库智能引擎（mode = "local-fallback"）
     */
    private AiChatResponse handleLocalFallback(String sessionId, String userMessage, EffectiveAiConfig config) {
        String replyBody = routeLocalFallback(userMessage);
        String fullReply = replyBody + FALLBACK_FOOTER;

        aiSessionMemory.appendUserMessage(sessionId, userMessage);
        aiSessionMemory.appendAssistantMessage(sessionId, fullReply);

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

        // 7. 具体线路详情/行程
        Long explicitTourId = extractTourId(msg);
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

        // 8. 多线路对比
        List<String> mentionedDests = matchMentionedDestinations(msg);
        if (containsAny(msg, "对比", "比较", "哪个好", "选哪个", "PK", "pk") || mentionedDests.size() >= 2) {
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

        // 9. 询问有哪些目的地/去哪玩/推荐地方
        if (containsAny(msg, "有哪些目的地", "有哪些地方", "去哪玩", "去哪里玩", "推荐地方", "目的地列表", "都有哪")) {
            String summary = aiTravelTools.listDestinationsAndTags();
            List<Tour> hot = tourService.getHotTours(4);
            if (hot != null && !hot.isEmpty()) {
                aiTravelTools.addTourListCard(hot, "热门在售线路推荐");
            }
            return summary;
        }

        // 10. 通用按目的地/预算/天数/关键词搜索线路
        String destName = mentionedDests.isEmpty() ? null : mentionedDests.get(0);
        BigDecimal maxPrice = extractMaxPrice(msg);
        Integer days = extractCount(DAYS_PATTERN, msg);
        Integer minDays = days != null ? Math.max(1, days - 1) : null;
        Integer maxDays = days != null ? days + 1 : null;
        String keyword = (destName == null && maxPrice == null && days == null) ? extractSearchKeyword(msg) : null;

        AiToolContext.notifyStatus("正在检索在售线路...");
        List<Tour> matchedTours = aiTravelTools.queryMatchingTours(keyword, destName, maxPrice, minDays, maxDays);
        if (!matchedTours.isEmpty()) {
            AiToolContext.addStep("按条件检索在售线路（命中 " + matchedTours.size() + " 条）");
            aiTravelTools.addTourListCard(matchedTours, destName != null ? (destName + "精选在售线路") : "为您匹配的在售旅游线路");
            aiTravelTools.recordTourSearchPageLink(keyword, destName, maxPrice, minDays, maxDays);
            return "为您找到 **" + matchedTours.size() + " 条真实在售旅游线路**，您可以点击卡片查看详情、对比或直接生成下单草稿。";
        }

        // 11. 兜底推荐热门线路 + 目的地概况
        aiTravelTools.listDestinationsAndTags();
        List<Tour> hot = tourService.getHotTours(4);
        if (hot != null && !hot.isEmpty()) {
            aiTravelTools.addTourListCard(hot, "GoBeyond 热门精选线路");
        }
        return "您好！我是 **GoBeyond 智能旅行助理**。暂未精准匹配到您的条件，已为您展示当前全部在售目的地与热门精选线路。您可以告诉我目的地、预算（如 5000 以内）或出行天数，也可以让我帮您生成**定制行程单**或**行前装备清单**。";
    }

    /**
     * 零耗时规则生成 2-3 条精准自然的下一步快捷追问
     */
    private List<String> buildFollowUps(List<AiCard> cards, String userMessage) {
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
                                "推荐近期热门精选线路",
                                "帮我规划一份 5 天定制行程单",
                                "帮我生成行前装备清单"
                        );
                    }
                    case "auth_required" -> {
                        return List.of(
                                "推荐热门在售精选线路",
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
                "有哪些热门目的地可以推荐？",
                "帮我规划一份 5 天定制行程单",
                "去川西需要带哪些装备清单"
        );
    }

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

    private void completeEmitter(SseEmitter emitter, AtomicBoolean completed) {
        if (completed.compareAndSet(false, true)) {
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // ignore
            }
        }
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
