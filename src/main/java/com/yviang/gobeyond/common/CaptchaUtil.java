package com.yviang.gobeyond.common;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 验证码工具类
 */
@Slf4j
@Component
public class CaptchaUtil {
    
    // 验证码缓存（实际项目中应该使用Redis等）
    private static final ConcurrentHashMap<String, String> captchaCache = new ConcurrentHashMap<>();
    
    // 验证码过期时间（5分钟）
    private static final long CAPTCHA_EXPIRE_TIME = 5 * 60 * 1000;
    
    private static final String CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int WIDTH = 120;
    private static final int HEIGHT = 40;
    private static final int CODE_LENGTH = 4;
    private static final int FONT_SIZE = 24;
    private static final int INTERFERENCE_LINE_COUNT = 8;
    
    /**
     * 生成验证码
     */
    public CaptchaCode generateCaptcha() {
        String code = generateCode();
        String uuid = UUID.randomUUID().toString();
        
        // 缓存验证码
        captchaCache.put(uuid, code);
        
        // 定时清除过期验证码
        new Thread(() -> {
            try {
                Thread.sleep(CAPTCHA_EXPIRE_TIME);
                captchaCache.remove(uuid);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }).start();
        
        BufferedImage image = createImage(code);
        return new CaptchaCode(image, code, uuid);
    }
    
    /**
     * 验证验证码
     */
    public boolean verifyCaptcha(String uuid, String inputCode) {
        if (uuid == null || inputCode == null) {
            return false;
        }
        
        String cachedCode = captchaCache.get(uuid);
        if (cachedCode == null) {
            return false;
        }
        
        // 验证后删除缓存
        captchaCache.remove(uuid);
        
        // 不区分大小写比较
        return cachedCode.equalsIgnoreCase(inputCode);
    }
    
    /**
     * 生成验证码图片的Base64字符串
     */
    public String generateCaptchaBase64() {
        CaptchaCode captchaCode = generateCaptcha();
        BufferedImage image = captchaCode.getImage();
        
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(image, "png", baos);
            byte[] imageBytes = baos.toByteArray();
            
            String base64Image = Base64.getEncoder().encodeToString(imageBytes);
            return "data:image/png;base64," + base64Image + "|" + captchaCode.getUuid();
        } catch (IOException e) {
            log.error("生成验证码图片失败", e);
            throw new RuntimeException("生成验证码失败");
        }
    }
    
    /**
     * 生成随机验证码
     */
    private String generateCode() {
        Random random = new Random();
        StringBuilder code = new StringBuilder();
        
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CHARS.charAt(random.nextInt(CHARS.length())));
        }
        
        return code.toString();
    }
    
    /**
     * 创建验证码图片
     */
    private BufferedImage createImage(String code) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2d = image.createGraphics();
        
        // 设置抗锯齿
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        
        // 填充背景
        g2d.setColor(Color.WHITE);
        g2d.fillRect(0, 0, WIDTH, HEIGHT);
        
        // 设置字体
        Font font = new Font("Arial", Font.BOLD, FONT_SIZE);
        g2d.setFont(font);
        
        // 绘制验证码
        Random random = new Random();
        for (int i = 0; i < code.length(); i++) {
            // 随机颜色
            g2d.setColor(new Color(
                random.nextInt(100) + 50,  // R: 50-149
                random.nextInt(100) + 50,  // G: 50-149
                random.nextInt(100) + 50   // B: 50-149
            ));
            
            // 随机角度
            double angle = (random.nextDouble() - 0.5) * 0.4; // -0.2 到 0.2 弧度
            
            // 计算字符位置
            int x = 20 + i * 25;
            int y = HEIGHT / 2 + 8;
            
            // 旋转并绘制字符
            g2d.translate(x, y);
            g2d.rotate(angle);
            g2d.drawString(String.valueOf(code.charAt(i)), 0, 0);
            g2d.rotate(-angle);
            g2d.translate(-x, -y);
        }
        
        // 添加干扰线
        for (int i = 0; i < INTERFERENCE_LINE_COUNT; i++) {
            g2d.setColor(new Color(
                random.nextInt(150) + 50,
                random.nextInt(150) + 50,
                random.nextInt(150) + 50
            ));
            
            int x1 = random.nextInt(WIDTH);
            int y1 = random.nextInt(HEIGHT);
            int x2 = random.nextInt(WIDTH);
            int y2 = random.nextInt(HEIGHT);
            
            g2d.drawLine(x1, y1, x2, y2);
        }
        
        // 添加噪点
        for (int i = 0; i < 100; i++) {
            int x = random.nextInt(WIDTH);
            int y = random.nextInt(HEIGHT);
            g2d.setColor(new Color(random.nextInt(255)));
            g2d.fillRect(x, y, 1, 1);
        }
        
        g2d.dispose();
        return image;
    }
}