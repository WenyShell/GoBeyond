package com.yviang.gobeyond.ai;

import com.yviang.gobeyond.ai.dto.AiCard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 单次 AI 对话的线程安全工具上下文（收集 @Tool 产出的结构化卡片、执行步骤、站内直达链接，并支持 SSE 实时状态回调）
 */
public final class AiToolContext {

    private static final ThreadLocal<ContextState> HOLDER = new ThreadLocal<>();

    private AiToolContext() {
    }

    public static void init() {
        init(null);
    }

    public static void init(Consumer<String> stepListener) {
        HOLDER.set(new ContextState(stepListener));
    }

    /**
     * 仅向 SSE 状态监听器推送实时进度（不重复写入最终 toolSteps 列表）
     */
    public static void notifyStatus(String status) {
        if (status == null || status.isBlank()) {
            return;
        }
        ContextState state = HOLDER.get();
        if (state != null) {
            state.emitStatus(status);
        }
    }

    public static void addStep(String step) {
        if (step == null || step.isBlank()) {
            return;
        }
        ContextState state = HOLDER.get();
        if (state != null) {
            state.toolSteps.add(step);
            state.emitStatus(step);
        }
    }

    public static void addCard(AiCard card) {
        if (card == null) {
            return;
        }
        ContextState state = HOLDER.get();
        if (state != null) {
            state.cards.add(card);
        }
    }

    public static void setPageLink(String label, String path, Map<String, Object> query) {
        if (label == null || label.isBlank() || path == null || path.isBlank()) {
            return;
        }
        ContextState state = HOLDER.get();
        if (state != null) {
            Map<String, Object> link = new LinkedHashMap<>();
            link.put("label", label);
            link.put("path", path);
            link.put("query", query != null ? new LinkedHashMap<>(query) : new LinkedHashMap<>());
            state.pageLink = link;
        }
    }

    public static void setPageLinkIfAbsent(String label, String path, Map<String, Object> query) {
        ContextState state = HOLDER.get();
        if (state != null && state.pageLink == null) {
            setPageLink(label, path, query);
        }
    }

    public static Map<String, Object> getPageLink() {
        ContextState state = HOLDER.get();
        return (state != null && state.pageLink != null) ? new LinkedHashMap<>(state.pageLink) : null;
    }

    public static List<String> getSteps() {
        ContextState state = HOLDER.get();
        return state != null ? new ArrayList<>(state.toolSteps) : Collections.emptyList();
    }

    public static List<AiCard> getCards() {
        ContextState state = HOLDER.get();
        return state != null ? new ArrayList<>(state.cards) : Collections.emptyList();
    }

    public static void clear() {
        HOLDER.remove();
    }

    private static final class ContextState {
        private final List<String> toolSteps = new ArrayList<>();
        private final List<AiCard> cards = new ArrayList<>();
        private final Consumer<String> stepListener;
        private Map<String, Object> pageLink;
        private String lastEmittedStatus;

        private ContextState(Consumer<String> stepListener) {
            this.stepListener = stepListener;
        }

        private void emitStatus(String status) {
            if (stepListener == null || status.equals(lastEmittedStatus)) {
                return;
            }
            lastEmittedStatus = status;
            try {
                stepListener.accept(status);
            } catch (Exception ignored) {
                // SSE 客户端断开时不影响工具继续执行
            }
        }
    }
}
