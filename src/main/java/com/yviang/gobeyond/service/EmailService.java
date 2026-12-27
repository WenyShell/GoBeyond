package com.yviang.gobeyond.service;

import lombok.RequiredArgsConstructor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    public void sendVerificationCode(String to, String code) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom("weiyux26@163.com");
        message.setTo(to);
        message.setSubject("GoBeyond 验证码");
        message.setText("您的验证码是：" + code + "，5分钟内有效。请勿将验证码泄露给他人。");
        mailSender.send(message);
    }

    public void sendPasswordResetSuccess(String to) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom("3060491854@qq.com");
        message.setTo(to);
        message.setSubject("GoBeyond 密码重置成功");
        message.setText("您的密码已成功重置。如非本人操作，请及时联系客服。");
        mailSender.send(message);
    }
}
