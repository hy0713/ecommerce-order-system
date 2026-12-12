package com.ecommerce.service.impl;

import com.ecommerce.user.entity.User;
import com.ecommerce.common.feign.TokenValidateResult;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.security.Key;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Component
class Sessions {
    private final Key key;
    private final JwtParser parser;
    private final long lifetime;

    Sessions(@Value("${ecommerce.jwt.secret}") String secret,
             @Value("${ecommerce.jwt.expire-seconds}") long lifetime) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.parser = Jwts.parserBuilder().setSigningKey(key).build();
        this.lifetime = lifetime;
    }

    String issue(User account) {
        Instant now = Instant.now();
        return Jwts.builder().setSubject(account.getId().toString())
                .claim("role", account.getRole()).setId(UUID.randomUUID().toString())
                .setIssuedAt(Date.from(now)).setExpiration(Date.from(now.plusSeconds(lifetime)))
                .signWith(key, SignatureAlgorithm.HS256).compact();
    }

    TokenValidateResult read(String token) {
        var identity = new TokenValidateResult();
        try {
            Claims claims = parser.parseClaimsJws(token).getBody();
            identity.setUserId(Long.valueOf(claims.getSubject()));
            identity.setRole(claims.get("role", String.class));
            identity.setValid(true);
        } catch (IllegalArgumentException | JwtException invalid) {
            identity.setValid(false);
        }
        return identity;
    }
}
