package com.yviang.gobeyond.ai;

import com.yviang.gobeyond.exception.ForbiddenException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 轻量滑窗多轮会话记忆。会话 ID 用于查找，访问权限由当前用户或 Servlet 会话决定。
 *
 * <p><b>容量边界与防 OOM 策略</b>：单会话最多保留 {@value #MAX_MESSAGES_PER_SESSION} 条消息（约 8 轮问答），
 * 全局最多缓存 {@value #MAX_SESSIONS} 个活跃会话，达到上限时按 FIFO 淘汰最早创建的会话。</p>
 */
@Component
public class AiSessionMemory {

    /** 单个会话允许保留的最大消息条数（含用户消息与助理回复） */
    private static final int MAX_MESSAGES_PER_SESSION = 16;

    private static final int MAX_SESSIONS = 500;
    private final Map<String, Conversation> store = new LinkedHashMap<>();

    synchronized Conversation open(String sessionId, Owner owner) {
        requireOwner(owner);
        Conversation existing = store.get(sessionId);
        if (existing != null) {
            existing.requireOwner(owner);
            return existing;
        }
        if (store.size() >= MAX_SESSIONS) {
            var oldest = store.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
        Conversation conversation = new Conversation(owner);
        store.put(sessionId, conversation);
        return conversation;
    }

    synchronized void clear(String sessionId, Owner owner) {
        Conversation conversation = store.get(sessionId);
        if (conversation != null) {
            conversation.requireOwner(owner);
            store.remove(sessionId);
        }
    }

    private static void requireOwner(Owner owner) {
        if (owner == null) {
            throw new ForbiddenException("无权访问此 AI 会话");
        }
    }

    public record Owner(Long userId, String guestSessionId) {
    }

    static final class Conversation {
        private final Owner owner;
        private final Deque<Message> messages = new ArrayDeque<>();

        private Conversation(Owner owner) {
            this.owner = owner;
        }

        private void requireOwner(Owner candidate) {
            if (!owner.equals(candidate)) {
                throw new ForbiddenException("无权访问此 AI 会话");
            }
        }

        synchronized List<Message> messages() {
            return List.copyOf(messages);
        }

        synchronized void appendTurn(String userMessage, String reply) {
            messages.addLast(new UserMessage(userMessage));
            messages.addLast(new AssistantMessage(reply));
            while (messages.size() > MAX_MESSAGES_PER_SESSION) {
                messages.removeFirst();
            }
        }
    }
}
