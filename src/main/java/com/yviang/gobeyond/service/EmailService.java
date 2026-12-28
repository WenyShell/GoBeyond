package com.yviang.gobeyond.service;

import lombok.RequiredArgsConstructor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * 邮件通知基础设施服务。
 *
 * <p>基于 Spring {@link JavaMailSender} 发送账号安全类文本邮件（密码找回验证码与重置成功通知）；
 * 本类无状态、线程安全，依赖 SMTP 配置完成投递。</p>
 */
@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    /**
     * 向指定邮箱发送 6 位一次性验证码邮件（5 分钟有效）。
     *
     * @param to   收件人邮箱地址
     * @param code 6 位数字验证码
     */
    public void sendVerificationCode(String to, String code) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom("weiyux26@163.com");
        message.setTo(to);
        message.setSubject("GoBeyond 验证码");
        message.setText("您的验证码是：" + code + "，5分钟内有效。请勿将验证码泄露给他人。");
        mailSender.send(message);
    }

    /**
     * 向指定邮箱发送密码重置成功的安全提醒邮件。
     *
     * @param to 收件人邮箱地址
     */
    public void sendPasswordResetSuccess(String to) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom("3060491854@qq.com");
        message.setTo(to);
        message.setSubject("GoBeyond 密码重置成功");
        message.setText("您的密码已成功重置。如非本人操作，请及时联系客服。");
        mailSender.send(message);
    }
}
