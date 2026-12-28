package com.yviang.gobeyond.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 进程内一次性验证码管理：有界容量 + 严格 TTL + 一次性消费 + 错误次数上限。
 *
 * <p>底层使用固定容量的 LRU {@link LinkedHashMap}（同步保护），每次生成或核验时惰性清理过期记录；
 * 核验成功、过期或连续错误达到上限后立即移除，防止暴力枚举与内存无界增长。</p>
 */
@Service
public class VerificationCodeService {

    /** 默认最大同时存活验证码数量。 */
    public static final int DEFAULT_MAX_CAPACITY = 500;
    /** 验证码有效时长（毫秒）。 */
    public static final long CODE_EXPIRE_MILLIS = 5 * 60 * 1000;
    /** 单个验证码最多允许的错误尝试次数。 */
    public static final int MAX_VERIFY_ATTEMPTS = 5;

    private final int maxCapacity;
    private final int maxVerifyAttempts;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, CodeInfo> codeStorage;

    @org.springframework.beans.factory.annotation.Autowired
    public VerificationCodeService(
            @Value("${gobeyond.security.verification-code.max-capacity:500}") int maxCapacity,
            @Value("${gobeyond.security.verification-code.max-verify-attempts:5}") int maxVerifyAttempts) {
        this(maxCapacity, maxVerifyAttempts, Clock.systemUTC());
    }

    /** 供单元测试注入可控时钟与容量上限。 */
    public VerificationCodeService(int maxCapacity, int maxVerifyAttempts, Clock clock) {
        this.maxCapacity = Math.max(1, maxCapacity);
        this.maxVerifyAttempts = Math.max(1, maxVerifyAttempts);
        this.clock = clock;
        this.codeStorage = new LinkedHashMap<>(16, 0.75f, true);
    }

    public String generateCode(String key) {
        return generate(key, null);
    }

    public String generateCodeForEmail(String email) {
        return generate(email, email);
    }

    private String generate(String key, String email) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("验证码业务键不能为空");
        }
        String code = String.format("%06d", secureRandom.nextInt(1000000));
        synchronized (codeStorage) {
            purgeExpired();
            while (codeStorage.size() >= maxCapacity) {
                Iterator<String> iterator = codeStorage.keySet().iterator();
                if (!iterator.hasNext()) {
                    break;
                }
                iterator.next();
                iterator.remove();
            }
            codeStorage.put(key, new CodeInfo(code, clock.instant().plusMillis(CODE_EXPIRE_MILLIS), email));
        }
        return code;
    }

    /** 一次性核验；成功、过期或达到错误次数上限后立即移除记录。 */
    public boolean verifyCode(String key, String code) {
        if (key == null || code == null) {
            return false;
        }
        synchronized (codeStorage) {
            CodeInfo info = codeStorage.get(key);
            if (info == null) {
                return false;
            }
            if (!clock.instant().isBefore(info.expireTime)) {
                codeStorage.remove(key);
                return false;
            }
            if (info.code.equals(code)) {
                codeStorage.remove(key);
                return true;
            }
            info.failedAttempts++;
            if (info.failedAttempts >= maxVerifyAttempts) {
                codeStorage.remove(key);
            }
            return false;
        }
    }

    /** 判断指定键对应的验证码是否不存在或已过期。 */
    public boolean isCodeExpired(String key) {
        synchronized (codeStorage) {
            CodeInfo info = codeStorage.get(key);
            return info == null || !clock.instant().isBefore(info.expireTime);
        }
    }

    public void removeCode(String key) {
        synchronized (codeStorage) {
            codeStorage.remove(key);
        }
    }

    /** 当前缓存条目数（供单元测试断言有界容量与过期清理）。 */
    public int size() {
        synchronized (codeStorage) {
            purgeExpired();
            return codeStorage.size();
        }
    }

    private void purgeExpired() {
        Instant now = clock.instant();
        codeStorage.values().removeIf(info -> !now.isBefore(info.expireTime));
    }

    private static final class CodeInfo {
        private final String code;
        private final Instant expireTime;
        private final String email;
        private int failedAttempts;

        private CodeInfo(String code, Instant expireTime, String email) {
            this.code = code;
            this.expireTime = expireTime;
            this.email = email;
        }
    }
}
