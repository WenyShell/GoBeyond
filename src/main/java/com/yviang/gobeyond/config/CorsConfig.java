package com.yviang.gobeyond.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

/**
 * 全局 CORS 白名单配置：仅允许 {@code gobeyond.security.cors.allowed-origins} 中明确列出的精确 Origin，
 * 关闭 credentials，严禁通配符 Origin 与全部 Controller 上的 {@code @CrossOrigin} 注解并存。
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private final List<String> allowedOrigins;

    public CorsConfig(@Value("${gobeyond.security.cors.allowed-origins:http://localhost:8081,http://127.0.0.1:8081}") String origins) {
        List<String> parsed = Arrays.stream((origins == null ? "" : origins).split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();
        if (parsed.isEmpty()) {
            throw new IllegalArgumentException(
                    "gobeyond.security.cors.allowed-origins must contain at least one exact HTTP(S) origin");
        }
        for (String origin : parsed) {
            try {
                URI uri = URI.create(origin);
                if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                        || uri.getHost() == null || uri.getUserInfo() != null
                        || !uri.getRawPath().isEmpty() || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                    throw new IllegalArgumentException("Invalid origin: " + origin);
                }
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException(
                        "gobeyond.security.cors.allowed-origins must contain exact HTTP(S) origins, got: " + origin, ex);
            }
        }
        this.allowedOrigins = parsed;
    }

    public List<String> getAllowedOrigins() {
        return allowedOrigins;
    }

    /** 按 Spring MVC CORS 规则判断 Origin 是否命中白名单（单元测试断言拒绝非法 Origin）。 */
    public boolean isOriginAllowed(String origin) {
        return buildConfiguration().checkOrigin(origin) != null;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOrigins(allowedOrigins.toArray(String[]::new))
                .allowedMethods("GET", "HEAD", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(false)
                .maxAge(3600);
    }

    private CorsConfiguration buildConfiguration() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins);
        configuration.setAllowedMethods(List.of("GET", "HEAD", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(false);
        return configuration;
    }
}
