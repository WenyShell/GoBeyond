package com.yviang.gobeyond;

import com.yviang.gobeyond.common.CaptchaCode;
import com.yviang.gobeyond.common.CaptchaUtil;
import com.yviang.gobeyond.common.SecurityRateLimiter;
import com.yviang.gobeyond.service.VerificationCodeService;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证码有界容量、严格 TTL、一次性消费与频控器有界容量的安全回归测试。
 * 全部使用可控时钟，不依赖真实时间或外部服务。
 */
class CaptchaAndVerificationCodeSecurityUnitTest {

    private static final class MutableClock extends Clock {
        private Instant current;
        private final ZoneId zone;

        private MutableClock(Instant start) {
            this(start, ZoneOffset.UTC);
        }

        private MutableClock(Instant start, ZoneId zone) {
            this.current = start;
            this.zone = zone;
        }

        void advance(Duration duration) {
            current = current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(current, zone);
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    @Test
    void captcha_cacheIsBoundedAndEvictsOldestEntries() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        CaptchaUtil captchaUtil = new CaptchaUtil(2, clock);

        CaptchaCode first = captchaUtil.generateCaptcha();
        CaptchaCode second = captchaUtil.generateCaptcha();
        CaptchaCode third = captchaUtil.generateCaptcha();

        assertEquals(2, captchaUtil.size(), "缓存容量必须严格有界");
        assertFalse(captchaUtil.verifyCaptcha(first.getUuid(), first.getCode()), "最旧验证码应被 LRU 淘汰");
        assertTrue(captchaUtil.verifyCaptcha(second.getUuid(), second.getCode()));
        assertTrue(captchaUtil.verifyCaptcha(third.getUuid(), third.getCode()));
    }

    @Test
    void captcha_isOneTimeConsumableAndRejectsReplayAndWrongCode() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        CaptchaUtil captchaUtil = new CaptchaUtil(10, clock);

        CaptchaCode code = captchaUtil.generateCaptcha();
        assertTrue(captchaUtil.verifyCaptcha(code.getUuid(), code.getCode()));
        assertFalse(captchaUtil.verifyCaptcha(code.getUuid(), code.getCode()), "验证码读取后必须立即失效，禁止重放");

        CaptchaCode wrong = captchaUtil.generateCaptcha();
        assertFalse(captchaUtil.verifyCaptcha(wrong.getUuid(), "WRONG"));
        assertFalse(captchaUtil.verifyCaptcha(wrong.getUuid(), wrong.getCode()), "错误尝试同样必须一次性失效");
    }

    @Test
    void captcha_strictTtlExpiresAndIsPurged() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        CaptchaUtil captchaUtil = new CaptchaUtil(10, clock);

        CaptchaCode code = captchaUtil.generateCaptcha();
        clock.advance(Duration.ofMillis(CaptchaUtil.CAPTCHA_TTL_MILLIS));
        assertFalse(captchaUtil.verifyCaptcha(code.getUuid(), code.getCode()), "到达 TTL 边界即过期");
        assertEquals(0, captchaUtil.size());
    }

    @Test
    void emailVerificationCode_isBoundedTtlOneTimeAndAttemptLimited() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        VerificationCodeService service = new VerificationCodeService(2, 3, clock);

        service.generateCodeForEmail("a@example.com");
        String bCode = service.generateCodeForEmail("b@example.com");
        service.generateCodeForEmail("c@example.com");
        assertEquals(2, service.size(), "邮箱验证码存储容量必须严格有界");
        assertFalse(service.verifyCode("a@example.com", "x"), "最早写入的验证码应被淘汰");

        assertTrue(service.verifyCode("b@example.com", bCode));
        assertFalse(service.verifyCode("b@example.com", bCode), "验证码必须一次性消费");

        String ttlCode = service.generateCodeForEmail("ttl@example.com");
        clock.advance(Duration.ofMillis(VerificationCodeService.CODE_EXPIRE_MILLIS + 1));
        assertFalse(service.verifyCode("ttl@example.com", ttlCode), "超过 TTL 必须拒绝");
        assertEquals(0, service.size(), "过期条目应在惰性清理中移除");

        String limitedCode = service.generateCodeForEmail("attempt@example.com");
        for (int i = 0; i < VerificationCodeService.MAX_VERIFY_ATTEMPTS; i++) {
            assertFalse(service.verifyCode("attempt@example.com", "wrong"));
        }
        assertFalse(service.verifyCode("attempt@example.com", limitedCode),
                "连续错误达到上限后即使输入正确验证码也应失效");
    }

    @Test
    void rateLimiter_enforcesCooldownWindowAndBoundedCapacity() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        SecurityRateLimiter limiter = new SecurityRateLimiter(2, clock);

        assertTrue(limiter.tryAcquire("send:email:a", Duration.ofSeconds(60), 5, Duration.ofHours(1)));
        assertFalse(limiter.tryAcquire("send:email:a", Duration.ofSeconds(60), 5, Duration.ofHours(1)),
                "冷却期内必须拒绝");
        clock.advance(Duration.ofSeconds(59));
        assertFalse(limiter.tryAcquire("send:email:a", Duration.ofSeconds(60), 5, Duration.ofHours(1)));
        clock.advance(Duration.ofSeconds(1));
        assertTrue(limiter.tryAcquire("send:email:a", Duration.ofSeconds(60), 5, Duration.ofHours(1)));

        assertTrue(limiter.tryAcquire("window:key", Duration.ZERO, 2, Duration.ofHours(1)));
        assertTrue(limiter.tryAcquire("window:key", Duration.ZERO, 2, Duration.ofHours(1)));
        assertFalse(limiter.tryAcquire("window:key", Duration.ZERO, 2, Duration.ofHours(1)),
                "窗口内达到上限必须拒绝");

        for (int i = 0; i < 5; i++) {
            limiter.tryAcquire("capacity:" + i, Duration.ZERO, 10, Duration.ofHours(1));
        }
        assertEquals(2, limiter.size(), "频控条目数必须受 maxEntries 上限约束");
        clock.advance(Duration.ofHours(2));
        assertEquals(0, limiter.size(), "过期频控条目必须被清理");
    }
}
