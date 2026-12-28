package com.yviang.gobeyond.common;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * JWT 签发与校验工具。
 *
 * <p><b>密钥安全注入与平滑迁移</b>：Spring 启动时通过 {@code gobeyond.security.jwt.secret}
 * （绑定 {@code GOBEYOND_JWT_SECRET}）注入 Base64 密钥，解码后不少于 32 字节（HS256 要求）；
 * 可选配置 {@code gobeyond.security.jwt.legacy-secret} 作为 24~48h 双密钥兼容期的仅验签旧密钥，
 * 新令牌一律由主密钥签发。缺失/非法 Base64/弱密钥均直接拒绝启动，绝不使用生产弱默认密钥。</p>
 *
 * <p>校验器强制 {@code alg=HS256} 且要求 {@code exp} 非空。静态便捷方法保留以兼容既有单元测试；
 * 非 Spring 环境回退到明确标记的本地测试占位密钥，Spring 构造本 Bean 时以配置密钥覆盖静态引用。</p>
 */
@Component
public class JwtUtil {

    /** 仅用于本地单元测试的占位凭证，绝不可用于生产环境。 */
    static final String LOCAL_TEST_PLACEHOLDER_B64 = Base64.getEncoder().encodeToString(
            "GOBEYOND-LOCAL-UNIT-TEST-PLACEHOLDER-SECRET-NOT-FOR-PRODUCTION".getBytes(StandardCharsets.UTF_8));

    static final int MIN_KEY_BYTES = 32;
    private static final long EXPIRE_TIME = 24 * 60 * 60 * 1000;

    private static volatile SecretKey activeKey = parseKey(LOCAL_TEST_PLACEHOLDER_B64);
    private static volatile SecretKey legacyKey = null;

    public JwtUtil(@Value("${gobeyond.security.jwt.secret:}") String base64Secret,
                   @Value("${gobeyond.security.jwt.legacy-secret:}") String base64LegacySecret) {
        // 先完成全部校验再发布静态引用，避免非法配置中途污染正在使用的密钥
        SecretKey parsedActive = parseKey(base64Secret);
        SecretKey parsedLegacy = (base64LegacySecret == null || base64LegacySecret.isBlank())
                ? null : parseKey(base64LegacySecret);
        activeKey = parsedActive;
        legacyKey = parsedLegacy;
    }

    static SecretKey parseKey(String base64Secret) {
        if (base64Secret == null || base64Secret.isBlank()) {
            throw new IllegalArgumentException(
                    "gobeyond.security.jwt.secret must be configured via GOBEYOND_JWT_SECRET (Base64, >= 32 bytes)");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64Secret.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("gobeyond.security.jwt.secret must be valid Base64");
        }
        if (bytes.length < MIN_KEY_BYTES) {
            throw new IllegalArgumentException("gobeyond.security.jwt.secret must decode to at least 32 bytes for HS256");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    private static JwtParser buildParser(SecretKey secretKey) {
        return Jwts.parser().verifyWith(secretKey).build();
    }

    /** 生成有效期 24 小时的 HS256 JWT（始终由当前主密钥签发）。 */
    public static String generateToken(Long userId, String username) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", userId);
        claims.put("username", username);
        return Jwts.builder()
                .claims(claims)
                .expiration(Date.from(Instant.now().plus(Duration.ofMillis(EXPIRE_TIME))))
                .signWith(activeKey, Jwts.SIG.HS256)
                .compact();
    }

    /** 校验签名与有效期；兼容期内允许由 legacy-secret 签发的旧令牌。 */
    public static boolean validateToken(String token) {
        return parseClaims(token) != null;
    }

    /** 从有效令牌中解析用户 ID，无效或过期返回 {@code null}。 */
    public static Long getUserIdFromToken(String token) {
        Claims claims = parseClaims(token);
        return claims == null ? null : claims.get("userId", Long.class);
    }

    /** 从有效令牌中解析用户名，无效或过期返回 {@code null}。 */
    public static String getUsernameFromToken(String token) {
        Claims claims = parseClaims(token);
        return claims == null ? null : claims.get("username", String.class);
    }

    private static Claims parseClaims(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            return enforceContract(buildParser(activeKey).parseSignedClaims(token));
        } catch (JwtException | IllegalArgumentException ex) {
            SecretKey legacy = legacyKey;
            if (legacy == null) {
                return null;
            }
            try {
                return enforceContract(buildParser(legacy).parseSignedClaims(token));
            } catch (JwtException | IllegalArgumentException ignored) {
                return null;
            }
        }
    }

    /**
     * 强制校验令牌契约：仅接受 {@code alg=HS256} 且 {@code exp} 非空，
     * 杜绝算法混淆（{@code none}/RS256 等）与永不过期令牌。
     */
    private static Claims enforceContract(Jws<Claims> jws) {
        String algorithm = jws.getHeader().getAlgorithm();
        if (!Jwts.SIG.HS256.getId().equals(algorithm)) {
            throw new IllegalArgumentException("Unsupported JWT alg: " + algorithm);
        }
        Claims claims = jws.getPayload();
        if (claims == null || claims.getExpiration() == null) {
            throw new IllegalArgumentException("JWT must contain a non-null exp claim");
        }
        return claims;
    }
}
