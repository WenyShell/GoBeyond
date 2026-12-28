package com.yviang.gobeyond.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * 邮件通知基础设施服务。
 *
 * <p>发件人 {@code From} 严格绑定 {@code spring.mail.username} 配置，消除硬编码发件人与 SMTP
 * 认证账号不一致导致的拒发或发件人伪造风险。</p>
 */
@Service
public class EmailService {

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public EmailService(JavaMailSender mailSender,
                        @Value("${spring.mail.username}") String fromAddress) {
        if (fromAddress == null || fromAddress.isBlank()) {
            throw new IllegalArgumentException("spring.mail.username must be configured for outgoing mail");
        }
        this.mailSender = mailSender;
        this.fromAddress = fromAddress.trim();
    }

    /** 向指定邮箱发送 6 位一次性验证码邮件（5 分钟有效）。 */
    public void sendVerificationCode(String to, String code) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(to);
        message.setSubject("GoBeyond 验证码");
        message.setText("您的验证码是：" + code + "，5分钟内有效。请勿将验证码泄露给他人。");
        mailSender.send(message);
    }

    /** 向指定邮箱发送密码重置成功的安全提醒邮件。 */
    public void sendPasswordResetSuccess(String to) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(to);
        message.setSubject("GoBeyond 密码重置成功");
        message.setText("您的密码已成功重置。如非本人操作，请及时联系客服。");
        mailSender.send(message);
    }
}
