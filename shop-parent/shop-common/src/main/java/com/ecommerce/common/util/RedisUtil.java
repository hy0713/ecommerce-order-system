package com.ecommerce.common.util;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Redis 工具类：基于 StringRedisTemplate + Jackson JSON 序列化
 */
@Slf4j
@Component
public class RedisUtil {

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    public RedisUtil(StringRedisTemplate stringRedisTemplate, ObjectMapper objectMapper) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
    }

    public void set(String key, String value) {
        stringRedisTemplate.opsForValue().set(key, value);
    }

    public void set(String key, String value, long timeout, TimeUnit unit) {
        stringRedisTemplate.opsForValue().set(key, value, timeout, unit);
    }

    public String get(String key) {
        return stringRedisTemplate.opsForValue().get(key);
    }

    public void setObject(String key, Object value) {
        setObject(key, value, null, null);
    }

    /**
     * 缓存对象，可指定过期时间（秒）
     */
    public void setObject(String key, Object value, Long timeoutSeconds) {
        setObject(key, value, timeoutSeconds, TimeUnit.SECONDS);
    }

    private void setObject(String key, Object value, Long timeout, TimeUnit unit) {
        try {
            String json = objectMapper.writeValueAsString(value);
            if (timeout != null && unit != null) {
                set(key, json, timeout, unit);
            } else {
                set(key, json);
            }
        } catch (JsonProcessingException e) {
            log.error("Redis 序列化失败，key={}", key, e);
        }
    }

    /**
     * 解析已读取的缓存，避免同一次缓存命中再次 GET。
     */
    public <T> T readObject(String json, Class<T> clazz) {
        if (StrUtil.isBlank(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, clazz);
        } catch (JsonProcessingException e) {
            log.error("Redis 反序列化失败，类型={}", clazz.getSimpleName(), e);
            return null;
        }
    }

    public void delete(String key) {
        stringRedisTemplate.delete(key);
    }

    public boolean hasKey(String key) {
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(key));
    }

}
