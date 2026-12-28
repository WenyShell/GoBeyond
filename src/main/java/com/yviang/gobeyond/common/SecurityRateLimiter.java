package com.yviang.gobeyond.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 进程内固定容量、TTL 清理的滑动/冷却频控器。
 *
 * <p>同时约束两次请求的最小冷却间隔与单个时间窗口内的最大次数，适用于找回密码验证码发送与
 * 重置码错误尝试场景；所有状态驻留内存且有界，避免无界 Map 引发 OOM。</p>
 */
@Component
public class SecurityRateLimiter {

    public static final int DEFAULT_MAX_ENTRIES = 1000;

    private final int maxEntries;
    private final Clock clock;
    private final Map<String, Window> windows = new LinkedHashMap<>(16, 0.75f, true);

    @org.springframework.beans.factory.annotation.Autowired
    public SecurityRateLimiter(@Value("${gobeyond.security.rate-limiter.max-entries:1000}") int maxEntries) {
        this(maxEntries, Clock.systemUTC());
    }

    /** 供单元测试注入可控时钟与容量上限。 */
    public SecurityRateLimiter(int maxEntries, Clock clock) {
        this.maxEntries = Math.max(1, maxEntries);
        this.clock = clock;
    }

    /**
     * 尝试获取一次操作配额。
     *
     * @param key           限流键（如 {@code send:email:...} 或 {@code send:ip:...}）
     * @param cooldown      相邻两次请求的最小间隔
     * @param maxPerWindow  窗口内最大允许次数
     * @param window        计数窗口长度
     * @return 允许返回 {@code true}；处于冷却或已超窗口上限返回 {@code false}
     */
    public boolean tryAcquire(String key, Duration cooldown, int maxPerWindow, Duration window) {
        if (key == null || key.isBlank()) {
            return false;
        }
        Instant now = clock.instant();
        synchronized (windows) {
            purgeExpired(now);
            Window current = windows.get(key);
            if (current != null) {
                if (cooldown != null && !cooldown.isZero()
                        && now.isBefore(current.lastAttempt.plus(cooldown))) {
                    return false;
                }
                if (current.windowStart.plus(window).isBefore(now) || !now.isBefore(current.windowStart.plus(window))) {
                    current.windowStart = now;
                    current.count = 0;
                }
                if (current.count >= maxPerWindow) {
                    return false;
                }
                current.count++;
                current.lastAttempt = now;
                current.expiresAt = now.plus(window).plus(cooldown == null ? Duration.ZERO : cooldown);
            } else {
                while (windows.size() >= maxEntries) {
                    Iterator<String> iterator = windows.keySet().iterator();
                    if (!iterator.hasNext()) {
                        break;
                    }
                    iterator.next();
                    iterator.remove();
                }
                windows.put(key, new Window(now, now, 1,
                        now.plus(window).plus(cooldown == null ? Duration.ZERO : cooldown)));
            }
            return true;
        }
    }

    /** 手动清除指定键的频控记录（例如密码重置成功后清空错误尝试计数）。 */
    public void reset(String key) {
        synchronized (windows) {
            windows.remove(key);
        }
    }

    /** 当前窗口条目数（供单元测试断言有界容量）。 */
    public int size() {
        synchronized (windows) {
            purgeExpired(clock.instant());
            return windows.size();
        }
    }

    private void purgeExpired(Instant now) {
        windows.values().removeIf(window -> !now.isBefore(window.expiresAt));
    }

    private static final class Window {
        private Instant windowStart;
        private Instant lastAttempt;
        private int count;
        private Instant expiresAt;

        private Window(Instant windowStart, Instant lastAttempt, int count, Instant expiresAt) {
            this.windowStart = windowStart;
            this.lastAttempt = lastAttempt;
            this.count = count;
            this.expiresAt = expiresAt;
        }
    }
}
