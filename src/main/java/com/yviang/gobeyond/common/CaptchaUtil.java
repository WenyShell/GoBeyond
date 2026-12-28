package com.yviang.gobeyond.common;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 图形验证码工具：有界容量 + 严格 TTL 过期 + 一次性消费。
 *
 * <p>不再为每个验证码创建后台清理线程（防止线程与内存无界增长），改用固定容量 LRU 缓存并在
 * 生成/核验时同步惰性清理过期条目；每次核验（无论成败）均立即移除该 UUID，杜绝验证码重放。</p>
 */
@Slf4j
@Component
public class CaptchaUtil {

    /** 默认最大同时存活验证码数量。 */
    public static final int DEFAULT_MAX_CAPACITY = 500;
    /** 验证码有效期（毫秒）。 */
    public static final long CAPTCHA_TTL_MILLIS = 5 * 60 * 1000;

    private static final String CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int WIDTH = 120;
    private static final int HEIGHT = 40;
    private static final int CODE_LENGTH = 4;
    private static final int FONT_SIZE = 24;
    private static final int INTERFERENCE_LINE_COUNT = 8;

    private final int maxCapacity;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, CaptchaEntry> cache;

    @org.springframework.beans.factory.annotation.Autowired
    public CaptchaUtil(@Value("${gobeyond.security.captcha.max-capacity:500}") int maxCapacity) {
        this(maxCapacity, Clock.systemUTC());
    }

    /** 供单元测试注入可控时钟以验证严格 TTL 过期。 */
    public CaptchaUtil(int maxCapacity, Clock clock) {
        this.maxCapacity = Math.max(1, maxCapacity);
        this.clock = clock;
        this.cache = new LinkedHashMap<>(16, 0.75f, true);
    }

    /** 生成验证码并写入有界缓存。 */
    public CaptchaCode generateCaptcha() {
        String code = generateCode();
        String uuid = java.util.UUID.randomUUID().toString();
        synchronized (cache) {
            purgeExpired();
            while (cache.size() >= maxCapacity) {
                Iterator<String> iterator = cache.keySet().iterator();
                if (!iterator.hasNext()) {
                    break;
                }
                iterator.next();
                iterator.remove();
            }
            cache.put(uuid, new CaptchaEntry(code, clock.instant().plusMillis(CAPTCHA_TTL_MILLIS)));
        }
        BufferedImage image = createImage(code);
        return new CaptchaCode(image, code, uuid);
    }

    /** 一次性核验验证码：读取后立即失效，过期、未知 UUID 或错误均返回 {@code false}。 */
    public boolean verifyCaptcha(String uuid, String inputCode) {
        if (uuid == null || inputCode == null) {
            return false;
        }
        CaptchaEntry entry;
        synchronized (cache) {
            entry = cache.remove(uuid);
            purgeExpired();
        }
        if (entry == null || !clock.instant().isBefore(entry.expiresAt)) {
            return false;
        }
        return entry.code.equalsIgnoreCase(inputCode.trim());
    }

    /** 当前缓存条目数（单元测试断言有界容量与过期清理）。 */
    public int size() {
        synchronized (cache) {
            purgeExpired();
            return cache.size();
        }
    }

    private void purgeExpired() {
        Instant now = clock.instant();
        cache.values().removeIf(entry -> !now.isBefore(entry.expiresAt));
    }

    private String generateCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CHARS.charAt(secureRandom.nextInt(CHARS.length())));
        }
        return code.toString();
    }

    private BufferedImage createImage(String code) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2d = image.createGraphics();

        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        g2d.setColor(Color.WHITE);
        g2d.fillRect(0, 0, WIDTH, HEIGHT);

        g2d.setFont(new Font("Arial", Font.BOLD, FONT_SIZE));

        for (int i = 0; i < code.length(); i++) {
            g2d.setColor(new Color(
                    secureRandom.nextInt(100) + 50,
                    secureRandom.nextInt(100) + 50,
                    secureRandom.nextInt(100) + 50
            ));
            double angle = (secureRandom.nextDouble() - 0.5) * 0.4;
            int x = 20 + i * 25;
            int y = HEIGHT / 2 + 8;
            g2d.translate(x, y);
            g2d.rotate(angle);
            g2d.drawString(String.valueOf(code.charAt(i)), 0, 0);
            g2d.rotate(-angle);
            g2d.translate(-x, -y);
        }

        for (int i = 0; i < INTERFERENCE_LINE_COUNT; i++) {
            g2d.setColor(new Color(
                    secureRandom.nextInt(150) + 50,
                    secureRandom.nextInt(150) + 50,
                    secureRandom.nextInt(150) + 50
            ));
            g2d.drawLine(secureRandom.nextInt(WIDTH), secureRandom.nextInt(HEIGHT),
                    secureRandom.nextInt(WIDTH), secureRandom.nextInt(HEIGHT));
        }

        for (int i = 0; i < 100; i++) {
            g2d.setColor(new Color(secureRandom.nextInt(255)));
            g2d.fillRect(secureRandom.nextInt(WIDTH), secureRandom.nextInt(HEIGHT), 1, 1);
        }

        g2d.dispose();
        return image;
    }

    /** 生成验证码图片的 Base64 字符串，格式 {@code data:image/png;base64,...|uuid}。 */
    public String generateCaptchaBase64() {
        CaptchaCode captchaCode = generateCaptcha();
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(captchaCode.getImage(), "png", baos);
            String base64Image = Base64.getEncoder().encodeToString(baos.toByteArray());
            return "data:image/png;base64," + base64Image + "|" + captchaCode.getUuid();
        } catch (IOException e) {
            log.error("生成验证码图片失败", e);
            throw new IllegalStateException("生成验证码失败", e);
        }
    }

    private static final class CaptchaEntry {
        private final String code;
        private final Instant expiresAt;

        private CaptchaEntry(String code, Instant expiresAt) {
            this.code = code;
            this.expiresAt = expiresAt;
        }
    }
}
