package com.yviang.gobeyond.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.interceptor.AuthInterceptor;
import com.yviang.gobeyond.service.UserService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.concurrent.TimeUnit;

/**
 * Web 配置：注册共享 {@link AuthInterceptor}（JWT 认证 + 管理员边界）与静态资源映射。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final UserService userService;
    private final String adminPathPrefix;

    public WebConfig(UserService userService,
                     @Value("${gobeyond.security.admin-path-prefix:/api/admin/}") String adminPathPrefix) {
        this.userService = userService;
        this.adminPathPrefix = adminPathPrefix;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor())
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/images/**");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/images/**", "/api/images/**")
                .addResourceLocations("classpath:/static/images/")
                .setCacheControl(CacheControl.maxAge(7, TimeUnit.DAYS).cachePublic());
    }

    @Bean
    public AuthInterceptor authInterceptor() {
        return new AuthInterceptor(userService, new ObjectMapper(), adminPathPrefix);
    }
}
