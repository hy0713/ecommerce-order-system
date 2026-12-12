package com.ecommerce.config;

import com.ecommerce.order.interceptor.UserIdFeignRequestInterceptor;
import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FeignConfig {

    @Value("${ecommerce.internal.token:}")
    private String internalToken;

    @Bean
    public RequestInterceptor userIdFeignRequestInterceptor() {
        return new UserIdFeignRequestInterceptor(internalToken);
    }
}
