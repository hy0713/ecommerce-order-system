package com.ecommerce.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.ecommerce.common.entity.ProductInfo;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.common.feign.StockDeductDTO;
import com.ecommerce.common.feign.StockDeductResult;
import com.ecommerce.common.util.RedisUtil;
import com.ecommerce.mapper.ProductCategoryMapper;
import com.ecommerce.mapper.ProductInfoMapper;
import com.ecommerce.service.ProductService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.util.ArrayList;
import java.sql.Connection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// H2 MySQL 模式：执行真实 Mapper SQL 和 Spring 事务，覆盖行锁流程；不替代 MySQL 集成验收。
class ProductStockTest {
    private JdbcTemplate jdbc;
    private Connection database;
    private ProductInfoMapper mapper;
    private RedisUtil redis;
    private ProductService first;
    private ProductService second;

    @BeforeEach
    void setUp() throws Exception {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=MySQL;LOCK_TIMEOUT=10000", "sa", "");
        database = ds.getConnection();
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE TABLE product_info (id BIGINT PRIMARY KEY, category_id BIGINT, name VARCHAR(128),"
                + "price DECIMAL(10,2), stock INT, description VARCHAR(1000), icon VARCHAR(255), status INT,"
                + "version INT, create_time TIMESTAMP, update_time TIMESTAMP)");
        jdbc.update("INSERT INTO product_info (id, name, price, stock, status, version) VALUES (1,'test',10,5,1,0)");
        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        var plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        configuration.addInterceptor(plugins);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(new ClassPathResource("mapper/ProductInfoMapper.xml"));
        mapper = new SqlSessionTemplate(factory.getObject()).getMapper(ProductInfoMapper.class);
        redis = mock(RedisUtil.class);
        var transactions = new DataSourceTransactionManager(ds);
        first = service(transactions);
        second = service(transactions);
    }

    private ProductService service(DataSourceTransactionManager transactions) {
        var target = new ProductServiceImpl(mapper, mock(ProductCategoryMapper.class), redis);
        var proxy = new ProxyFactory(target);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (ProductService) proxy.getProxy();
    }

    @AfterEach
    void closeDatabase() throws Exception {
        database.close();
    }

    @Test
    void twentyRequestsAcrossTwoServiceInstancesSellOnlyFive() throws Exception {
        var executor = Executors.newFixedThreadPool(20);
        var start = new CountDownLatch(1);
        List<Future<StockDeductResult>> calls = new ArrayList<>();
        try {
            for (int i = 0; i < 20; i++) {
                ProductService service = i % 2 == 0 ? first : second;
                calls.add(executor.submit(() -> {
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return service.deductStock(request());
                }));
            }
            start.countDown();
            int success = 0;
            for (var call : calls) {
                var result = call.get(15, TimeUnit.SECONDS);
                if (result.isSuccess()) success++;
                else assertEquals(3003, result.getCode());
            }
            assertEquals(5, success);
            assertEquals(0, value("stock"));
            assertEquals(5, value("version"));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void concurrentRestoresUseAtomicIncrement() throws Exception {
        var executor = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> calls = new ArrayList<>();
            for (int i = 0; i < 20; i++) calls.add(executor.submit(() -> first.restoreStock(1L, 1)));
            for (var call : calls) call.get(15, TimeUnit.SECONDS);
            assertEquals(25, value("stock"));
            assertEquals(20, value("version"));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void staleAdminEditCannotOverwriteStockChange() {
        ProductInfo stale = mapper.selectById(1L);
        assertTrue(first.deductStock(request()).isSuccess());
        stale.setStock(100);
        assertEquals(0, mapper.updateById(stale));
        assertEquals(4, value("stock"));
    }

    @Test
    void cacheFailureRollsBackDeduction() {
        doThrow(new IllegalStateException("redis unavailable")).when(redis).delete(anyString());
        assertThrows(IllegalStateException.class, () -> first.deductStock(request()));
        assertEquals(5, value("stock"));
        assertEquals(0, value("version"));
    }

    @Test
    void missingProductRestoreFails() {
        assertThrows(BusinessException.class, () -> first.restoreStock(999L, 1));
        verifyNoInteractions(redis);
    }

    private int value(String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM product_info WHERE id=1", Integer.class);
    }

    private StockDeductDTO request() {
        var dto = new StockDeductDTO();
        dto.setProductId(1L);
        dto.setQuantity(1);
        return dto;
    }
}
