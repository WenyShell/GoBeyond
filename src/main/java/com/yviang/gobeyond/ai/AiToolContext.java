package com.yviang.gobeyond.ai;

import com.yviang.gobeyond.ai.dto.AiCard;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * 单次 AI 对话的线程级工具上下文（基于 {@link ThreadLocal} 实现请求隔离）。
 *
 * <p><b>核心职责</b>：</p>
 * <ul>
 *   <li>收集 {@link AiTravelTools} 在一次对话轮次中产出的结构化卡片（{@link AiCard}）、执行步骤轨迹与站内直达链接；</li>
 *   <li>透传匿名访客标识 {@code visitorId}（来自请求头 {@code X-Visitor-Id}），供推荐工具识别访客会话画像；</li>
 *   <li>支持挂载 SSE 实时状态监听器，在工具执行期间实时向前端推送进度提示并自动去重；</li>
 *   <li>缓存本轮推荐工具的轻量元信息（{@link RecommendationMeta}），供 {@link AiAssistantService} 零额外开销生成动态追问。</li>
 * </ul>
 *
 * <p><b>线程安全与 ThreadLocal 生命周期约束</b>：调用方必须在对话开始前显式调用 {@link #init()} /
 * {@link #init(Consumer, String)}，并严格在 {@code try-finally} 块中调用 {@link #clear()} 执行
 * {@code ThreadLocal.remove()}，防止线程池（Servlet 线程或 SSE 异步工作线程）复用导致的数据串扰与内存泄漏。</p>
 */
public final class AiToolContext {

    private static final ThreadLocal<ContextState> HOLDER = new ThreadLocal<>();

    private AiToolContext() {
    }

    /**
     * 初始化当前线程的默认空上下文（无 SSE 监听器，无访客标识）。
     */
    public static void init() {
        init(null, null, null);
    }

    /**
     * 初始化当前线程的工具上下文并挂载 SSE 状态监听器（无访客标识，向后兼容旧调用方）。
     *
     * @param stepListener 工具执行进度回调，可为 {@code null}
     */
    public static void init(Consumer<String> stepListener) {
        init(stepListener, (String) null);
    }

    /**
     * 初始化当前线程的工具上下文，同时绑定 SSE 状态监听器与匿名访客标识。
     *
     * @param stepListener 工具执行进度回调，可为 {@code null}
     * @param visitorId    请求头 {@code X-Visitor-Id} 透传的匿名访客标识，可为空
     */
    public static void init(Consumer<String> stepListener, String visitorId) {
        init(stepListener, visitorId, (EffectiveAiConfig) null);
    }

    /**
     * 初始化当前线程的工具上下文，同时挂载 SSE 监听器与凭据脱敏函数（供服务端配置探测与对话链路使用）。
     *
     * @param stepListener 工具执行进度回调，可为 {@code null}
     * @param config       当前生效配置，用于脱敏工具输出中的明文凭据，可为 {@code null}
     */
    static void init(Consumer<String> stepListener, EffectiveAiConfig config) {
        init(stepListener, null, config);
    }

    /**
     * 初始化当前线程的工具上下文，同时绑定访客标识与凭据脱敏函数。
     *
     * @param stepListener 工具执行进度回调，可为 {@code null}
     * @param visitorId    请求头 {@code X-Visitor-Id} 透传的匿名访客标识，可为空
     * @param config       当前生效配置，用于脱敏工具输出中的明文凭据，可为 {@code null}
     */
    static void init(Consumer<String> stepListener, String visitorId, EffectiveAiConfig config) {
        UnaryOperator<String> redact = config != null && config.hasApiKey() ? config::redactApiKey : null;
        HOLDER.set(new ContextState(stepListener, normalizeVisitorId(visitorId), redact));
    }

    /**
     * 设置或覆盖当前线程上下文中的匿名访客标识。
     *
     * @param visitorId 访客标识，空白串会被归一化为 {@code null}
     */
    public static void setVisitorId(String visitorId) {
        ContextState state = HOLDER.get();
        if (state != null) {
            state.visitorId = normalizeVisitorId(visitorId);
        }
    }

    /**
     * 获取当前线程绑定的匿名访客标识。
     *
     * @return 归一化后的访客标识；未初始化上下文或未携带时返回 {@code null}
     */
    public static String getVisitorId() {
        ContextState state = HOLDER.get();
        return state != null ? state.visitorId : null;
    }

    /**
     * 仅向 SSE 状态监听器推送实时进度（不写入最终 {@code toolSteps} 轨迹列表），常用于工具执行前的耗时提示。
     *
     * @param status 面向用户的进度提示文案，空白串会被忽略
     */
    public static void notifyStatus(String status) {
        if (status == null || status.isBlank()) {
            return;
        }
        ContextState state = HOLDER.get();
        if (state != null) {
            state.emitStatus(state.safeText(status));
        }
    }

    /**
     * 追加一条工具执行轨迹步骤，并同步触发 SSE 实时状态回调。
     *
     * @param step 步骤摘要文案，空白串会被忽略
     */
    public static void addStep(String step) {
        if (step == null || step.isBlank()) {
            return;
        }
        ContextState state = HOLDER.get();
        if (state != null) {
            String safeStep = state.safeText(step);
            state.toolSteps.add(safeStep);
            state.emitStatus(safeStep);
        }
    }

    /**
     * 追加一张本轮对话产出的结构化交互卡片。
     *
     * @param card 交互卡片对象，为 {@code null} 时忽略
     */
    public static void addCard(AiCard card) {
        if (card == null) {
            return;
        }
        ContextState state = HOLDER.get();
        if (state != null) {
            state.cards.add(state.safeCard(card));
        }
    }

    /**
     * 设置本轮对话关联的站内直达链接（若已有链接则覆盖为更具体的目标页）。
     *
     * @param label 按钮展示文案
     * @param path  站内路由路径（需在前端白名单内，如 {@code /tours}、{@code /tour/1}、{@code /destination/1}）
     * @param query 可选查询参数映射，将进行防御性拷贝
     */
    public static void setPageLink(String label, String path, Map<String, Object> query) {
        if (label == null || label.isBlank() || path == null || path.isBlank()) {
            return;
        }
        ContextState state = HOLDER.get();
        if (state != null) {
            Map<String, Object> link = new LinkedHashMap<>();
            link.put("label", state.safeText(label));
            link.put("path", state.safeText(path));
            link.put("query", query != null ? state.safeMap(query) : new LinkedHashMap<>());
            state.pageLink = link;
        }
    }

    /**
     * 仅在当前上下文尚未设置站内直达链接时写入默认链接，避免低优先级通用链接覆盖具体详情页或筛选页链接。
     *
     * @param label 按钮展示文案
     * @param path  站内路由路径
     * @param query 可选查询参数映射
     */
    public static void setPageLinkIfAbsent(String label, String path, Map<String, Object> query) {
        ContextState state = HOLDER.get();
        if (state != null && state.pageLink == null) {
            setPageLink(label, path, query);
        }
    }

    /**
     * 获取本轮对话最终生效的站内直达链接快照。
     *
     * @return 链接对象副本；若未设置则返回 {@code null}
     */
    public static Map<String, Object> getPageLink() {
        ContextState state = HOLDER.get();
        return (state != null && state.pageLink != null) ? new LinkedHashMap<>(state.pageLink) : null;
    }

    /**
     * 记录本轮推荐工具的上下文元信息（策略、是否个性化、用户登录与偏好配置状态等），供动态追问生成器使用。
     *
     * @param meta 推荐上下文元信息，可为 {@code null}
     */
    public static void setRecommendationMeta(RecommendationMeta meta) {
        ContextState state = HOLDER.get();
        if (state != null) {
            state.recommendationMeta = meta;
        }
    }

    /**
     * 读取本轮推荐工具记录的上下文元信息。
     *
     * @return 推荐元信息；若本轮未调用推荐工具或上下文未初始化则返回 {@code null}
     */
    public static RecommendationMeta getRecommendationMeta() {
        ContextState state = HOLDER.get();
        return state != null ? state.recommendationMeta : null;
    }

    /**
     * 获取本轮已收集的全部工具执行步骤副本。
     *
     * @return 步骤列表副本；上下文未初始化时返回空列表
     */
    public static List<String> getSteps() {
        ContextState state = HOLDER.get();
        return state != null ? new ArrayList<>(state.toolSteps) : Collections.emptyList();
    }

    /**
     * 获取本轮已收集的全部结构化交互卡片副本。
     *
     * @return 卡片列表副本；上下文未初始化时返回空列表
     */
    public static List<AiCard> getCards() {
        ContextState state = HOLDER.get();
        return state != null ? new ArrayList<>(state.cards) : Collections.emptyList();
    }

    /**
     * 清理当前线程的上下文状态，必须在请求或异步任务结束的 {@code finally} 块中调用以杜绝 ThreadLocal 泄漏。
     */
    public static void clear() {
        HOLDER.remove();
    }

    private static String normalizeVisitorId(String visitorId) {
        if (visitorId == null) {
            return null;
        }
        String trimmed = visitorId.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 单轮推荐工具执行元信息（不可变值对象），用于在不触发额外数据库查询的前提下辅助生成贴合真实状态的动态追问。
     *
     * @param scene                  推荐场景：{@code personalized} 或 {@code similar}
     * @param strategy               推荐引擎返回的策略编码（如 {@code active_hybrid}、{@code cold_start}、{@code similar_tour}）
     * @param personalized           是否已进入真实个性化推荐模式
     * @param authenticated          当前对话用户是否已登录
     * @param hasExplicitPreferences 当前用户是否已配置显式旅行偏好
     * @param destinationName        本轮请求中指定的目的地名称（可选）
     * @param baseTourTitle          相似推荐场景下的基准线路标题（可选）
     * @param maxPrice               本轮请求中指定的最高预算（可选）
     */
    public record RecommendationMeta(
            String scene,
            String strategy,
            boolean personalized,
            boolean authenticated,
            boolean hasExplicitPreferences,
            String destinationName,
            String baseTourTitle,
            BigDecimal maxPrice
    ) {
    }

    private static final class ContextState {
        private final List<String> toolSteps = new ArrayList<>();
        private final List<AiCard> cards = new ArrayList<>();
        private final Consumer<String> stepListener;
        private final UnaryOperator<String> redact;
        private String visitorId;
        private Map<String, Object> pageLink;
        private RecommendationMeta recommendationMeta;
        /** 记录最近一次已推送的 SSE 状态文本，避免紧邻的 notifyStatus/addStep 发送重复进度帧 */
        private String lastEmittedStatus;

        private ContextState(Consumer<String> stepListener, String visitorId, UnaryOperator<String> redact) {
            this.stepListener = stepListener;
            this.visitorId = visitorId;
            this.redact = redact;
        }

        private String safeText(String value) {
            return redact == null ? value : redact.apply(value);
        }

        private AiCard safeCard(AiCard card) {
            if (redact == null) {
                return card;
            }
            return AiCard.builder()
                    .type(safeText(card.getType())).title(safeText(card.getTitle()))
                    .message(safeText(card.getMessage())).redirect(safeText(card.getRedirect()))
                    .payload(safeMap(card.getPayload())).items(safeItems(card.getItems()))
                    .orders(safeItems(card.getOrders())).inquiries(safeItems(card.getInquiries()))
                    .build();
        }

        private List<Map<String, Object>> safeItems(List<Map<String, Object>> items) {
            return items == null ? null : items.stream().map(this::safeMap).toList();
        }

        private Map<String, Object> safeMap(Map<String, Object> map) {
            if (map == null) {
                return null;
            }
            Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((key, value) -> copy.put(safeText(key), safeValue(value)));
            return copy;
        }

        private Object safeValue(Object value) {
            if (value instanceof String text) {
                return safeText(text);
            }
            if (value instanceof List<?> list) {
                return list.stream().map(this::safeValue).toList();
            }
            if (value instanceof Map<?, ?> map) {
                Map<Object, Object> copy = new LinkedHashMap<>();
                map.forEach((key, item) -> copy.put(safeValue(key), safeValue(item)));
                return copy;
            }
            return value;
        }

        private void emitStatus(String status) {
            if (stepListener == null || status.equals(lastEmittedStatus)) {
                return;
            }
            lastEmittedStatus = status;
            try {
                stepListener.accept(status);
            } catch (Exception ignored) {
                // SSE 客户端提前断开时静默忽略回调异常，不影响工具继续完成查询与记忆回写
            }
        }
    }
}
