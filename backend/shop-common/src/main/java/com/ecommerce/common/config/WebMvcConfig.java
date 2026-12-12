package com.ecommerce.common.config;

import com.ecommerce.common.interceptor.UserHeaderInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {
    private final UserHeaderInterceptor identity;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(identity).addPathPatterns("/api/**");
    }
}
