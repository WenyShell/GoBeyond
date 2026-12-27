package com.yviang.gobeyond.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.interceptor.AuthInterceptor;
import com.yviang.gobeyond.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web配置类
 */
@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final UserService userService;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor())
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/images/**");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/images/**", "/api/images/**")
                .addResourceLocations("classpath:/static/images/");
    }

    @Bean
    public AuthInterceptor authInterceptor() {
        return new AuthInterceptor(userService, new ObjectMapper());
    }
}
