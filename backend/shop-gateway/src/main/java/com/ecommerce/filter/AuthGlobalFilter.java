package com.ecommerce.filter;

import com.ecommerce.common.constant.AuthConstant;
import com.ecommerce.common.feign.TokenValidateResult;
import com.ecommerce.common.result.Result;
import com.ecommerce.common.result.ResultCode;
import com.ecommerce.common.util.InternalTokenGuard;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerExchangeFilterFunction;
import org.springframework.cloud.gateway.filter.*;
import org.springframework.core.Ordered;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import java.time.Duration;
import java.util.Map;
import static com.ecommerce.common.constant.AuthConstant.*;

@Component
public class AuthGlobalFilter implements GlobalFilter, Ordered {
    private record Validation(int code, TokenValidateResult data) {}

    private final String internal;
    private final WebClient users;
    private final ObjectMapper json;

    public AuthGlobalFilter(@Value("${ecommerce.internal.token}") String secret, ObjectMapper json,
                            ReactorLoadBalancerExchangeFilterFunction loadBalancer) {
        InternalTokenGuard.validate(secret, "gateway");
        this.internal = secret;
        this.json = json;
        users = WebClient.builder().filter(loadBalancer).baseUrl("http://shop-user")
                .defaultHeader(HEADER_INTERNAL_TOKEN, secret).build();
    }

    public int getOrder() { return -100; }

    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        var request = exchange.getRequest();
        String path = request.getURI().getPath();
        String method = request.getMethodValue();
        if (AuthConstant.hasDotSegment(path) || isInternalPath(path) || path.equals("/api/auth/validate")) {
            return error(exchange, ResultCode.NOT_FOUND);
        }
        String auth = request.getHeaders().getFirst(HEADER_AUTHORIZATION);
        if (isPublic(method, path) || (isOptionalAuth(method, path) && auth == null)) {
            return forward(exchange, chain, null);
        }
        if (auth == null || !auth.startsWith(BEARER_PREFIX)) return error(exchange, ResultCode.UNAUTHORIZED);
        return users.post().uri("/api/auth/validate").bodyValue(Map.of("token", auth.substring(BEARER_PREFIX.length())))
                .retrieve().bodyToMono(Validation.class).timeout(Duration.ofSeconds(5))
                .defaultIfEmpty(new Validation(500, null))
                .onErrorReturn(new Validation(500, null))
                .flatMap(result -> {
                    var identity = result.data();
                    if (result.code() >= 500 && result.code() < 600) return error(exchange, ResultCode.ERROR);
                    if (result.code()!=200 || identity==null || !identity.isValid() || identity.getUserId()==null)
                        return error(exchange, ResultCode.UNAUTHORIZED);
                    return forward(exchange, chain, identity);
                });
    }

    private Mono<Void> forward(ServerWebExchange exchange, GatewayFilterChain chain, TokenValidateResult user) {
        var safe = exchange.getRequest().mutate().headers(headers -> {
            headers.remove(HEADER_USER_ID);
            headers.remove(HEADER_USER_ROLE);
            headers.set(HEADER_INTERNAL_TOKEN, internal);
            if (user != null) {
                headers.set(HEADER_USER_ID, user.getUserId().toString());
                headers.set(HEADER_USER_ROLE, ROLE_ADMIN.equals(user.getRole()) ? ROLE_ADMIN : ROLE_USER);
            }
        }).build();
        return chain.filter(exchange.mutate().request(safe).build());
    }

    private Mono<Void> error(ServerWebExchange exchange, ResultCode code) {
        var response = exchange.getResponse();
        response.setRawStatusCode(code.getCode());
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        try {
            var bytes = json.writeValueAsBytes(Result.error(code));
            return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
        } catch (JsonProcessingException failure) {
            return Mono.error(failure);
        }
    }
}
