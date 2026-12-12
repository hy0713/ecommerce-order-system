package com.ecommerce.filter;

import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.ecommerce.common.result.Result;
import com.ecommerce.common.result.ResultCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

@Slf4j
@Component
public class BlockExceptionFilter implements GlobalFilter, Ordered {

    private final ObjectMapper objectMapper;

    public BlockExceptionFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return chain.filter(exchange)
                .onErrorResume(BlockException.class, e -> {
                    log.warn("网关限流触发：path={}, ex={}", exchange.getRequest().getURI().getPath(),
                            e.getClass().getSimpleName());
                    return writeTooManyRequests(exchange);
                });
    }

    private Mono<Void> writeTooManyRequests(ServerWebExchange exchange) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(Result.error(ResultCode.TOO_MANY_REQUESTS));
        } catch (Exception ex) {
            bytes = "{\"code\":429,\"message\":\"请求过于频繁，请稍后重试\"}".getBytes(StandardCharsets.UTF_8);
        }
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return Integer.MIN_VALUE;
    }
}
