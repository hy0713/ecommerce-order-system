package com.ecommerce.service.impl;

import com.ecommerce.product.util.RedisUtil;
import com.ecommerce.mapper.ProductCategoryMapper;
import com.ecommerce.mapper.ProductInfoMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductCacheTest {
    @Test
    @SuppressWarnings("unchecked")
    void hitReadsRedisOnceAndDoesNotQueryDatabase() {
        var template = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenReturn("{\"id\":\"1\",\"name\":\"cached\"}");
        var products = mock(ProductInfoMapper.class);
        var categories = mock(ProductCategoryMapper.class);
        var service = new ProductServiceImpl(products, categories, new RedisUtil(template, new ObjectMapper()), mock(com.ecommerce.mapper.StockOperationMapper.class));
        assertEquals("cached", service.detail(1L).getName());
        verify(values, times(1)).get("ecommerce:product:detail:1");
        verifyNoInteractions(products, categories);
    }
}
