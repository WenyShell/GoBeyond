package com.yviang.gobeyond;

import com.yviang.gobeyond.config.CorsConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CORS 白名单收口回归测试：仅允许显式配置的精确 HTTP(S) Origin，拒绝通配符与非法 Origin。
 */
class CorsSecurityConfigUnitTest {

    @Test
    void allowlistPermitsLocalDevOrigins_andRejectsUnknownOrigins() {
        CorsConfig corsConfig = new CorsConfig("http://localhost:8081, http://127.0.0.1:8081");

        assertEquals(List.of("http://localhost:8081", "http://127.0.0.1:8081"),
                corsConfig.getAllowedOrigins());
        assertTrue(corsConfig.isOriginAllowed("http://localhost:8081"));
        assertTrue(corsConfig.isOriginAllowed("http://127.0.0.1:8081"));

        assertFalse(corsConfig.isOriginAllowed("http://evil.example"));
        assertFalse(corsConfig.isOriginAllowed("https://evil.example"));
        assertFalse(corsConfig.isOriginAllowed("http://localhost:8081.evil.example"));
        assertFalse(corsConfig.isOriginAllowed("http://localhost:8082"));
        assertFalse(corsConfig.isOriginAllowed("null"));
    }

    @Test
    void wildcardOrMalformedOriginsAreRejectedAtStartup() {
        assertThrows(IllegalArgumentException.class, () -> new CorsConfig("*"));
        assertThrows(IllegalArgumentException.class, () -> new CorsConfig("http://localhost:8081,*"));
        assertThrows(IllegalArgumentException.class, () -> new CorsConfig("http://user@localhost:8081"));
        assertThrows(IllegalArgumentException.class, () -> new CorsConfig("http://localhost:8081/path"));
        assertThrows(IllegalArgumentException.class, () -> new CorsConfig("localhost:8081"));
        assertThrows(IllegalArgumentException.class, () -> new CorsConfig(""));
    }

    @Test
    void httpsOriginsAreSupportedWhenExplicitlyConfigured() {
        CorsConfig corsConfig = new CorsConfig("https://app.gobeyond.example");
        assertTrue(corsConfig.isOriginAllowed("https://app.gobeyond.example"));
        assertFalse(corsConfig.isOriginAllowed("http://app.gobeyond.example"));
    }
}
