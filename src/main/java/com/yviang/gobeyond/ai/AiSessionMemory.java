package com.yviang.gobeyond.ai;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 轻量滑窗多轮会话记忆（每会话保留最近 16 条消息，限制总会话数防 OOM）
 */
@Component
public class AiSessionMemory {

    public static final int MAX_MESSAGES_PER_SESSION = 16;
    private static final int MAX_SESSIONS = 500;

    private final ConcurrentHashMap<String, Deque<Turn>> store = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<String> sessionOrder = new ConcurrentLinkedQueue<>();

    public void appendUserMessage(String sessionId, String content) {
        append(sessionId, "user", content);
    }

    public void appendAssistantMessage(String sessionId, String content) {
        append(sessionId, "assistant", content);
    }

    public void append(String sessionId, String role, String content) {
        if (sessionId == null || sessionId.isBlank() || content == null || content.isBlank()) {
            return;
        }
        Deque<Turn> deque = store.computeIfAbsent(sessionId, key -> {
            evictIfNeeded();
            sessionOrder.offer(key);
            return new ArrayDeque<>();
        });
        synchronized (deque) {
            deque.addLast(new Turn(role, content));
            while (deque.size() > MAX_MESSAGES_PER_SESSION) {
                deque.removeFirst();
            }
        }
    }

    public List<Message> getSpringAiMessages(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return Collections.emptyList();
        }
        Deque<Turn> deque = store.get(sessionId);
        if (deque == null) {
            return Collections.emptyList();
        }
        List<Message> result = new ArrayList<>();
        synchronized (deque) {
            for (Turn turn : deque) {
                if ("user".equals(turn.role)) {
                    result.add(new UserMessage(turn.content));
                } else {
                    result.add(new AssistantMessage(turn.content));
                }
            }
        }
        return result;
    }

    public int getMessageCount(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return 0;
        }
        Deque<Turn> deque = store.get(sessionId);
        if (deque == null) {
            return 0;
        }
        synchronized (deque) {
            return deque.size();
        }
    }

    public void clear(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        store.remove(sessionId);
    }

    private void evictIfNeeded() {
        while (store.size() >= MAX_SESSIONS) {
            String oldest = sessionOrder.poll();
            if (oldest == null) {
                break;
            }
            store.remove(oldest);
        }
    }

    private record Turn(String role, String content) {
    }
}
