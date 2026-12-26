package com.ecommerce.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.ecommerce.product.entity.ProductInfo;
import com.ecommerce.product.entity.ProductCategory;
import com.ecommerce.product.dto.ProductDTO;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.common.feign.StockDeductDTO;
import com.ecommerce.common.feign.StockDeductResult;
import com.ecommerce.product.util.RedisUtil;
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
    private DriverManagerDataSource dataSource;
    private ProductInfoMapper mapper;
    private RedisUtil redis;
    private com.ecommerce.mapper.StockOperationMapper operations;
    private ProductService first;
    private ProductService second;

    @BeforeEach
    void setUp() throws Exception {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=MySQL;LOCK_TIMEOUT=10000", "sa", "");
        dataSource = ds;
        database = ds.getConnection();
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE TABLE product_info (id BIGINT PRIMARY KEY, category_id BIGINT, name VARCHAR(128),"
                + "price DECIMAL(10,2), stock INT, description VARCHAR(1000), icon VARCHAR(255), status INT,"
                + "version INT, create_time TIMESTAMP, update_time TIMESTAMP)");
        jdbc.update("INSERT INTO product_info (id, name, price, stock, status, version) VALUES (1,'test',10,5,1,0)");
        jdbc.execute("CREATE TABLE order_master (order_no VARCHAR(32) PRIMARY KEY, order_status INT NOT NULL)");
        jdbc.execute("CREATE TABLE order_detail (order_no VARCHAR(32), product_id BIGINT)");
        jdbc.execute("CREATE TABLE stock_operation (operation_id VARCHAR(100) PRIMARY KEY, product_id BIGINT NOT NULL,"
                + "quantity INT NOT NULL, operation_type VARCHAR(16) NOT NULL, product_name VARCHAR(128), price DECIMAL(10,2))");
        var configuration = new MybatisConfiguration();
        configuration.addMapper(com.ecommerce.mapper.StockOperationMapper.class);
        configuration.setMapUnderscoreToCamelCase(true);
        var plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        configuration.addInterceptor(plugins);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(new ClassPathResource("mapper/ProductInfoMapper.xml"));
        var session = new SqlSessionTemplate(factory.getObject());
        mapper = session.getMapper(ProductInfoMapper.class);
        operations = session.getMapper(com.ecommerce.mapper.StockOperationMapper.class);
        redis = mock(RedisUtil.class);
        var transactions = new DataSourceTransactionManager(ds);
        first = service(transactions);
        second = service(transactions);
    }

    private ProductService service(DataSourceTransactionManager transactions) {
        var categories = mock(ProductCategoryMapper.class);
        when(categories.selectById(1L)).thenReturn(new ProductCategory());
        var target = new ProductServiceImpl(mapper, categories, redis, operations);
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
            for (int i = 0; i < 20; i++) calls.add(executor.submit(() -> first.restoreStock(restore(UUID.randomUUID().toString(), 1L, 1))));
            for (var call : calls) call.get(15, TimeUnit.SECONDS);
            assertEquals(25, value("stock"));
            assertEquals(20, value("version"));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void deletionWaitsForEveryUnpaidOrderOfThisProduct() {
        jdbc.update("INSERT INTO order_master VALUES ('a',0),('b',0),('other',0)");
        jdbc.update("INSERT INTO order_detail VALUES ('a',1),('b',1),('b',2),('other',2)");
        assertEquals(3006, assertThrows(BusinessException.class, () -> first.delete(1L)).getCode());
        verifyNoInteractions(redis);
        jdbc.update("UPDATE order_master SET order_status=1 WHERE order_no='a'");
        assertThrows(BusinessException.class, () -> first.delete(1L));
        assertEquals(5, value("stock"));
        jdbc.update("UPDATE order_master SET order_status=4 WHERE order_no='b'");
        first.delete(1L);
        assertNull(mapper.selectById(1L));
        assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM order_detail", Integer.class));
        assertEquals(3001, assertThrows(BusinessException.class, () -> first.delete(1L)).getCode());
    }

    @Test
    void deletionCannotSlipBetweenDeductionAndOrderCommitOrCancellationAndRestore() {
        var debit = request();
        debit.setOperationId("DEDUCT:123:1");
        assertTrue(first.deductStock(debit).isSuccess());
        assertThrows(BusinessException.class, () -> second.delete(1L));
        jdbc.update("INSERT INTO order_master VALUES ('123',4)");
        jdbc.update("INSERT INTO order_detail VALUES ('123',1)");
        assertThrows(BusinessException.class, () -> second.delete(1L));
        first.restoreStock(restore("ORDER_CANCEL:123:1",1L,1));
        second.delete(1L);
        assertNull(mapper.selectById(1L));
    }

    @Test
    void paidAndRolledBackPurchasesReleaseDeletionGuard() {
        var debit = request();
        debit.setOperationId("DEDUCT:456:1");
        assertTrue(first.deductStock(debit).isSuccess());
        jdbc.update("INSERT INTO order_master VALUES ('456',1)");
        jdbc.update("INSERT INTO order_detail VALUES ('456',1)");
        debit.setOperationId("DEDUCT:789:1");
        assertTrue(first.deductStock(debit).isSuccess());
        first.restoreStock(restore("CREATE_FAIL:789:1",1L,1));
        second.delete(1L);
        assertNull(mapper.selectById(1L));
    }

    @Test
    void editingAnOldProductFormMustNotUndoAPurchase() {
        var original = first.detailFresh(1L);
        var form = new ProductDTO();
        form.setName("renamed");
        form.setCategoryId(1L);
        form.setPrice(original.getPrice());
        form.setStock(original.getStock());
        form.setVersion(original.getVersion());
        assertTrue(second.deductStock(request()).isSuccess());
        assertThrows(BusinessException.class, () -> first.update(1L, form));
        form.setVersion(null);
        assertThrows(BusinessException.class, () -> first.update(1L, form));
        assertEquals(4, value("stock"));
        assertEquals("test", first.detailFresh(1L).getName());
        var refreshed = first.detailFresh(1L);
        form.setVersion(refreshed.getVersion());
        form.setStock(refreshed.getStock());
        first.update(1L, form);
        assertEquals("renamed", first.detailFresh(1L).getName());
        assertEquals(4, value("stock"));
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
    void cacheFailureAfterCommitDoesNotUndoDeduction() {
        doThrow(new IllegalStateException("redis unavailable")).when(redis).delete(anyString());
        assertTrue(first.deductStock(request()).isSuccess());
        assertEquals(4, value("stock"));
        assertEquals(1, value("version"));
    }

    @Test
    void missingProductRestoreFails() {
        assertThrows(BusinessException.class, () -> first.restoreStock(restore("missing", 999L, 1)));
        verifyNoInteractions(redis);
    }

    @Test
    void replayDeductionReturnsOriginalSnapshotWithoutDeductingAgain() {
        var dto = request();
        assertEquals("test", first.deductStock(dto).getProductName());
        jdbc.update("UPDATE product_info SET name='changed', price=99, status=0 WHERE id=1");
        var replay = second.deductStock(dto);
        assertTrue(replay.isSuccess());
        assertEquals("test", replay.getProductName());
        assertEquals(0, java.math.BigDecimal.TEN.compareTo(replay.getPrice()));
        assertEquals(4, value("stock"));
        dto.setQuantity(2);
        assertThrows(BusinessException.class, () -> second.deductStock(dto));
        assertEquals(4, value("stock"));
    }

    @Test
    void concurrentSameRestoreIsAppliedOnce() throws Exception {
        var pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> calls = new ArrayList<>();
            for (int i = 0; i < 20; i++) calls.add(pool.submit(() -> first.restoreStock(restore("lost-response", 1L, 2))));
            for (var call : calls) call.get(15, TimeUnit.SECONDS);
            assertEquals(7, value("stock"));
            assertEquals(1, value("version"));
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM stock_operation", Integer.class));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void ledgerFailureRollsBackStockAndDoesNotEvictCache() {
        jdbc.execute("ALTER TABLE stock_operation ADD CONSTRAINT reject_all CHECK (quantity < 0)");
        assertThrows(RuntimeException.class, () -> first.deductStock(request()));
        assertEquals(5, value("stock"));
        verifyNoInteractions(redis);
    }

    @Test
    void cacheEvictionObservesCommittedDatabaseState() {
        doAnswer(call -> {
            // 绕过 Spring 绑定连接，提交后新连接必须已经读到最新库存。
            try (var connection = dataSource.getConnection(); var statement = connection.createStatement();
                 var result = statement.executeQuery("SELECT stock FROM product_info WHERE id=1")) {
                assertTrue(result.next());
                assertEquals(4, result.getInt(1));
            }
            return true;
        }).when(redis).delete(anyString());
        assertTrue(first.deductStock(request()).isSuccess());
        verify(redis).delete(anyString());
    }

    private com.ecommerce.common.feign.StockRestoreDTO restore(String id, Long product, int quantity) {
        var dto = new com.ecommerce.common.feign.StockRestoreDTO();
        dto.setOperationId(id);
        dto.setProductId(product);
        dto.setQuantity(quantity);
        return dto;
    }

    private int value(String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM product_info WHERE id=1", Integer.class);
    }

    private StockDeductDTO request() {
        var dto = new StockDeductDTO();
        dto.setOperationId(UUID.randomUUID().toString());
        dto.setProductId(1L);
        dto.setQuantity(1);
        return dto;
    }
}
