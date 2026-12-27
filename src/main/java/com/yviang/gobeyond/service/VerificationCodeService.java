package com.yviang.gobeyond.service;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class VerificationCodeService {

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

    public String generateCode(String key) {
        String code = String.format("%06d", new Random().nextInt(1000000));
        long expireTime = System.currentTimeMillis() + CODE_EXPIRE_MINUTES * 60 * 1000;
        codeStorage.put(key, new CodeInfo(code, expireTime, null));
        return code;
    }

    public String generateCodeForEmail(String email) {
        String code = String.format("%06d", new Random().nextInt(1000000));
        long expireTime = System.currentTimeMillis() + CODE_EXPIRE_MINUTES * 60 * 1000;
        codeStorage.put(email, new CodeInfo(code, expireTime, email));
        return code;
    }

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
            codeStorage.remove(key);
            return true;
        }
        return false;
    }

    public boolean isCodeExpired(String key) {
        CodeInfo info = codeStorage.get(key);
        if (info == null) {
            return true;
        }
        return System.currentTimeMillis() > info.expireTime;
    }

    public void removeCode(String key) {
        codeStorage.remove(key);
    }
}
