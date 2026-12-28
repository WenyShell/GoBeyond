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
 * 进程内轻量滑窗多轮会话记忆组件。
 *
 * <p><b>容量边界与防 OOM 策略</b>：</p>
 * <ul>
 *   <li>单个会话仅保留最近 {@value #MAX_MESSAGES_PER_SESSION} 条消息（约 8 轮问答），超出后从队头滚动淘汰；</li>
 *   <li>全局最多缓存 {@value #MAX_SESSIONS} 个并发活跃会话，达到上限时按 FIFO 顺序淘汰最早创建的会话。</li>
 * </ul>
 *
 * <p><b>线程安全语义</b>：外层使用 {@link ConcurrentHashMap} 管理会话映射，单会话消息双端队列通过
 * {@code synchronized (deque)} 细粒度加锁，避免跨会话锁竞争，同时保证读写遍历的快照一致性。</p>
 */
@Component
public class AiSessionMemory {

    /** 单个会话允许保留的最大消息条数（含用户消息与助理回复） */
    public static final int MAX_MESSAGES_PER_SESSION = 16;

    /** 进程内允许同时驻留的最大会话总数上限 */
    private static final int MAX_SESSIONS = 500;

    private final ConcurrentHashMap<String, Deque<Turn>> store = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<String> sessionOrder = new ConcurrentLinkedQueue<>();

    /**
     * 向指定会话追加一条用户消息。
     *
     * @param sessionId 会话唯一标识，空白串时静默忽略
     * @param content   用户输入文本，空白串时静默忽略
     */
    public void appendUserMessage(String sessionId, String content) {
        append(sessionId, "user", content);
    }

    /**
     * 向指定会话追加一条助理回复消息。
     *
     * @param sessionId 会话唯一标识，空白串时静默忽略
     * @param content   助理回复文本，空白串时静默忽略
     */
    public void appendAssistantMessage(String sessionId, String content) {
        append(sessionId, "assistant", content);
    }

    /**
     * 向指定会话追加一条带角色标记的历史消息，并维护单会话滑窗上限。
     *
     * @param sessionId 会话唯一标识
     * @param role      消息角色（{@code user} 或 {@code assistant}）
     * @param content   消息正文内容
     */
    public void append(String sessionId, String role, String content) {
        if (sessionId == null || sessionId.isBlank() || content == null || content.isBlank()) {
            return;
        }
        // 新建会话槽位前先触发总会话数淘汰检查，避免长期运行导致堆内存无界增长
        Deque<Turn> deque = store.computeIfAbsent(sessionId, key -> {
            evictIfNeeded();
            sessionOrder.offer(key);
            return new ArrayDeque<>();
        });
        synchronized (deque) {
            deque.addLast(new Turn(role, content));
            // 维持固定滑窗大小，丢弃超出窗口的最早历史消息
            while (deque.size() > MAX_MESSAGES_PER_SESSION) {
                deque.removeFirst();
            }
        }
    }

    /**
     * 导出指定会话的历史消息为 Spring AI {@link Message} 列表快照，可直接传入 {@code ChatClient.messages(...)}。
     *
     * @param sessionId 会话唯一标识
     * @return 按时间正序排列的消息列表快照；会话不存在或标识为空时返回空列表
     */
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

    /**
     * 查询指定会话当前保留的消息条数。
     *
     * @param sessionId 会话唯一标识
     * @return 当前滑窗内消息条数（不存在时返回 0）
     */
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

    /**
     * 清空指定会话的全部历史记忆。
     *
     * @param sessionId 会话唯一标识，空白串时静默忽略
     */
    public void clear(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        store.remove(sessionId);
    }

    /**
     * 当活跃会话数达到上限时，按创建先后顺序淘汰最旧会话，防止 OOM。
     */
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
