package com.yviang.gobeyond.common;

import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

/**
 * JwtUtil 密钥注入、弱密钥拒绝、双密钥兼容期与令牌契约（HS256 + exp 必填）回归测试。
 */
class JwtUtilSecurityUnitTest {

    private static final String KEY_A = Base64.getEncoder().encodeToString(
            "A".repeat(64).getBytes(StandardCharsets.UTF_8));
    private static final String KEY_B = Base64.getEncoder().encodeToString(
            "B".repeat(64).getBytes(StandardCharsets.UTF_8));

    @AfterEach
    void restoreLocalTestKey() {
        new JwtUtil(JwtUtil.LOCAL_TEST_PLACEHOLDER_B64, "");
    }

    @Test
    void missingWeakOrMalformedSecretsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new JwtUtil("", ""));
        assertThrows(IllegalArgumentException.class, () -> new JwtUtil(null, ""));
        assertThrows(IllegalArgumentException.class, () -> new JwtUtil("not-base64!!!", ""));
        String shortSecret = Base64.getEncoder().encodeToString("too-short".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> new JwtUtil(shortSecret, ""));
        assertThrows(IllegalArgumentException.class, () -> new JwtUtil(KEY_A, shortSecret));
    }

    @Test
    void failedLegacyKeyValidationDoesNotCorruptActiveSigningKey() {
        new JwtUtil(KEY_A, "");
        String token = JwtUtil.generateToken(42L, "alice");

        assertThrows(IllegalArgumentException.class, () -> new JwtUtil(KEY_B, "weak-legacy"));
        assertTrue(JwtUtil.validateToken(token), "非法配置不得污染当前生效密钥");
    }

    @Test
    void configuredSecretSignsAndVerifiesTokensWithExpectedClaims() {
        new JwtUtil(KEY_A, "");

        String token = JwtUtil.generateToken(42L, "alice");
        assertTrue(JwtUtil.validateToken(token));
        assertEquals(42L, JwtUtil.getUserIdFromToken(token));
        assertEquals("alice", JwtUtil.getUsernameFromToken(token));
    }

    @Test
    void legacySecretAllowsDualKeyVerificationWindow_whileNewTokensUsePrimaryKey() {
        new JwtUtil(KEY_B, "");
        String legacyToken = JwtUtil.generateToken(7L, "legacy-user");

        // 兼容期：主密钥 KEY_A 签发新令牌，旧密钥 KEY_B 仅用于验证旧令牌
        new JwtUtil(KEY_A, KEY_B);
        assertTrue(JwtUtil.validateToken(legacyToken));
        assertEquals(7L, JwtUtil.getUserIdFromToken(legacyToken));

        String newToken = JwtUtil.generateToken(8L, "new-user");
        assertTrue(JwtUtil.validateToken(newToken));

        // 兼容期结束后，旧密钥签发令牌必须失效
        new JwtUtil(KEY_A, "");
        assertTrue(JwtUtil.validateToken(newToken));
        assertFalse(JwtUtil.validateToken(legacyToken));
    }

    @Test
    void tokenContractRejectsMissingExpiredWrongAlgAndWrongSignature() {
        new JwtUtil(KEY_A, "");
        SecretKey key = new SecretKeySpec(Base64.getDecoder().decode(KEY_A), "HmacSHA256");
        SecretKey otherKey = new SecretKeySpec(Base64.getDecoder().decode(KEY_B), "HmacSHA256");
        long future = System.currentTimeMillis() + 60_000L;

        String missingExp = Jwts.builder()
                .claim("userId", 5L)
                .signWith(key, Jwts.SIG.HS256)
                .compact();
        assertFalse(JwtUtil.validateToken(missingExp), "必须要求 exp 非空");

        String expired = Jwts.builder()
                .claim("userId", 5L)
                .expiration(new Date(System.currentTimeMillis() - 60_000L))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
        assertFalse(JwtUtil.validateToken(expired), "过期令牌必须拒绝");

        String hs512 = Jwts.builder()
                .claim("userId", 5L)
                .expiration(new Date(future))
                .signWith(key, Jwts.SIG.HS512)
                .compact();
        assertFalse(JwtUtil.validateToken(hs512), "仅允许 alg=HS256");

        String wrongSignature = Jwts.builder()
                .claim("userId", 5L)
                .expiration(new Date(future))
                .signWith(otherKey, Jwts.SIG.HS256)
                .compact();
        assertFalse(JwtUtil.validateToken(wrongSignature), "错误签名必须拒绝");

        String unsecured = Jwts.builder()
                .claim("userId", 5L)
                .expiration(new Date(future))
                .compact();
        assertFalse(JwtUtil.validateToken(unsecured), "alg=none 必须拒绝");
    }
}
