package com.yviang.gobeyond.service;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进程内一次性验证码管理服务。
 *
 * <p><b>线程安全与防重放语义</b>：底层使用 {@link ConcurrentHashMap} 存储 6 位数字验证码及过期时间戳
 * （默认有效期 5 分钟），核验通过或检测到过期后立即移除记录，防止同一验证码被重复使用。</p>
 */
@Service
public class VerificationCodeService {

    /** 验证码有效时长（分钟） */
    private static final long CODE_EXPIRE_MINUTES = 5;
    private static final Map<String, CodeInfo> codeStorage = new ConcurrentHashMap<>();

    private static class CodeInfo {
        String code;
        long expireTime;
        String email;

        CodeInfo(String code, long expireTime, String email) {
            this.code = code;
            this.expireTime = expireTime;
            this.email = email;
        }
    }

    /**
     * 为指定业务键生成 6 位数字验证码并覆盖存储（5 分钟有效）。
     *
     * @param key 业务标识键（如手机号或会话键）
     * @return 生成的 6 位补零数字验证码
     */
    public String generateCode(String key) {
        String code = String.format("%06d", new Random().nextInt(1000000));
        long expireTime = System.currentTimeMillis() + CODE_EXPIRE_MINUTES * 60 * 1000;
        codeStorage.put(key, new CodeInfo(code, expireTime, null));
        return code;
    }

    /**
     * 为指定邮箱地址生成 6 位找回密码验证码并覆盖存储（5 分钟有效）。
     *
     * @param email 目标邮箱地址
     * @return 生成的 6 位补零数字验证码
     */
    public String generateCodeForEmail(String email) {
        String code = String.format("%06d", new Random().nextInt(1000000));
        long expireTime = System.currentTimeMillis() + CODE_EXPIRE_MINUTES * 60 * 1000;
        codeStorage.put(email, new CodeInfo(code, expireTime, email));
        return code;
    }

    /**
     * 核验验证码是否有效且未过期；验证成功后立即消费清除（一次性语义），过期记录同步清理。
     *
     * @param key  业务标识键或邮箱地址
     * @param code 用户提交的验证码
     * @return 校验通过返回 {@code true}，不存在、过期或不匹配返回 {@code false}
     */
    public boolean verifyCode(String key, String code) {
        CodeInfo info = codeStorage.get(key);
        if (info == null) {
            return false;
        }
        if (System.currentTimeMillis() > info.expireTime) {
            codeStorage.remove(key);
            return false;
        }
        if (info.code.equals(code)) {
            // 一次性验证码：核验成功后立即销毁防重放
            codeStorage.remove(key);
            return true;
        }
        return false;
    }

    /**
     * 判断指定键对应的验证码是否不存在或已超过有效期。
     *
     * @param key 业务标识键或邮箱地址
     * @return 不存在或已过期返回 {@code true}
     */
    public boolean isCodeExpired(String key) {
        CodeInfo info = codeStorage.get(key);
        if (info == null) {
            return true;
        }
        return System.currentTimeMillis() > info.expireTime;
    }

    /**
     * 主动移除指定键缓存的验证码。
     *
     * @param key 业务标识键或邮箱地址
     */
    public void removeCode(String key) {
        codeStorage.remove(key);
    }
}
