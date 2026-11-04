package com.ecommerce.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.ecommerce.common.dto.OrderCreateDTO;
import com.ecommerce.common.entity.UserAddress;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.common.feign.ProductFeignClient;
import com.ecommerce.common.feign.StockDeductResult;
import com.ecommerce.common.feign.UserFeignClient;
import com.ecommerce.common.result.Result;
import com.ecommerce.common.vo.OrderVO;
import com.ecommerce.mapper.*;
import com.ecommerce.service.OrderService;
import com.ecommerce.service.StockCompensationService;
import org.junit.jupiter.api.*;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.math.BigDecimal;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 真实 SQL/行锁/本地事务；Feign 和 MQ 隔离，不代表 MySQL 跨服务验收。 */
class CheckoutTransactionTest {
    private Connection keeper;
    private JdbcTemplate jdbc;
    private OrderService first;
    private OrderService second;
    private ProductFeignClient products;
    private RabbitTemplate rabbit;

    @BeforeEach
    void setUp() throws Exception {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=MySQL;LOCK_TIMEOUT=10000", "sa", "");
        keeper = ds.getConnection();
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE TABLE checkout_request(user_id BIGINT, request_id VARCHAR(64), request_hash VARCHAR(64),"
                + "order_id BIGINT, PRIMARY KEY(user_id,request_id))");
        jdbc.execute("CREATE TABLE shopping_cart(id BIGINT PRIMARY KEY, user_id BIGINT, product_id BIGINT, quantity INT,"
                + "selected INT, create_time TIMESTAMP, update_time TIMESTAMP, UNIQUE(user_id,product_id))");
        jdbc.execute("CREATE TABLE order_master(id BIGINT PRIMARY KEY, order_no VARCHAR(64), user_id BIGINT,"
                + "total_amount DECIMAL(10,2), order_status INT, receiver_name VARCHAR(128), receiver_phone VARCHAR(32),"
                + "receiver_address VARCHAR(255), pay_time TIMESTAMP, create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP, update_time TIMESTAMP)");
        jdbc.execute("CREATE TABLE order_detail(id BIGINT PRIMARY KEY, order_no VARCHAR(64), product_id BIGINT,"
                + "product_name VARCHAR(128), product_price DECIMAL(10,2), product_quantity INT, create_time TIMESTAMP)");
        jdbc.update("INSERT INTO shopping_cart(id,user_id,product_id,quantity,selected) VALUES(1,7,101,2,1)");
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(CheckoutRequestMapper.class);
        config.addMapper(ShoppingCartMapper.class);
        config.addMapper(OrderMasterMapper.class);
        config.addMapper(OrderDetailMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        factory.setConfiguration(config);
        var session = new SqlSessionTemplate(factory.getObject());
        products = mock(ProductFeignClient.class);
        when(products.deductStock(any())).thenReturn(Result.success(StockDeductResult.ok("test", BigDecimal.TEN)));
        var users = mock(UserFeignClient.class);
        when(users.getAddress(anyLong())).thenReturn(Result.success(new UserAddress()));
        rabbit = mock(RabbitTemplate.class);
        first = service(ds, session, users);
        second = service(ds, session, users);
    }

    private OrderService service(DriverManagerDataSource ds, SqlSessionTemplate session, UserFeignClient users) {
        var carts = session.getMapper(ShoppingCartMapper.class);
        var target = new OrderServiceImpl(session.getMapper(OrderMasterMapper.class), session.getMapper(OrderDetailMapper.class),
                carts, new CartServiceImpl(carts, products), products, users, rabbit,
                mock(StockCompensationService.class), session.getMapper(CheckoutRequestMapper.class));
        var proxy = new ProxyFactory(target);
        proxy.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(ds), new AnnotationTransactionAttributeSource()));
        return (OrderService) proxy.getProxy();
    }

    @AfterEach
    void close() throws Exception { keeper.close(); }

    @Test
    void sameRequestAcrossInstancesCreatesOnlyOneOrderAndReplaysResult() throws Exception {
        var orders = concurrent("same", "same");
        assertEquals(2, orders.size());
        assertEquals(orders.get(0).getId(), orders.get(1).getId());
        assertEquals(1, count("order_master"));
        assertEquals(0, count("shopping_cart"));
        verify(products, times(1)).deductStock(any());
        verify(rabbit, times(1)).convertAndSend(anyString(), anyString(), anyString());
        assertEquals(orders.get(0).getId(), first.create(7L, request("same")).getId());
    }

    @Test
    void differentRequestsCannotConsumeSameCartTwice() throws Exception {
        assertEquals(1, concurrent("one", "two").size());
        assertEquals(1, count("order_master"));
        assertEquals(1, count("checkout_request")); // 失败请求的占位随事务回滚
        verify(products, times(1)).deductStock(any());
    }

    @Test
    void directPurchaseLeavesExistingUnselectedCartUntouchedAndRejectsChangedReplay() {
        jdbc.update("UPDATE shopping_cart SET selected=0, quantity=8");
        var dto = request("direct");
        dto.setBuyNowProductId(101L);
        dto.setBuyNowQuantity(1);
        var order = first.create(7L, dto);
        assertEquals(1, order.getItems().get(0).getProductQuantity());
        assertEquals(8, jdbc.queryForObject("SELECT quantity FROM shopping_cart", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT selected FROM shopping_cart", Integer.class));
        assertEquals(order.getId(), second.create(7L, dto).getId());
        dto.setBuyNowQuantity(2);
        assertThrows(BusinessException.class, () -> first.create(7L, dto));
        verify(products, times(1)).deductStock(any());
    }

    @Test
    void failedRequestRollsBackReservationAndCanRetry() {
        when(products.deductStock(any())).thenThrow(new IllegalStateException("offline"));
        assertThrows(IllegalStateException.class, () -> first.create(7L, request("retry")));
        assertEquals(0, count("checkout_request"));
        assertEquals(1, count("shopping_cart"));
        doReturn(Result.success(StockDeductResult.ok("test", BigDecimal.TEN))).when(products).deductStock(any());
        assertNotNull(first.create(7L, request("retry")).getId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void dashboardAggregatesMoreThanOnePageAndFillsMissingDays() {
        LocalDate day = LocalDate.now().minusDays(2);
        for (int i = 0; i < 150; i++) {
            jdbc.update("INSERT INTO order_master(id,order_no,user_id,total_amount,order_status,create_time) VALUES(?,?,?,?,?,?)",
                    (long) i, "stats-" + i, 7, 10, i < 120 ? 1 : 4, day.atStartOfDay());
        }
        var stats = first.stats();
        var counts = (Map<Integer, Long>) stats.get("statusCounts");
        assertEquals(120L, counts.get(1));
        assertEquals(30L, counts.get(4));
        assertEquals(0, new BigDecimal("1200").compareTo((BigDecimal) stats.get("totalSales")));
        var trend = (List<Map<String, Object>>) stats.get("trend");
        assertEquals(30, trend.size());
        assertEquals(day.toString(), trend.get(27).get("date"));
        assertEquals(0, new BigDecimal("1200").compareTo((BigDecimal) trend.get(27).get("amount")));
        assertEquals(BigDecimal.ZERO, trend.get(29).get("amount"));
    }

    private List<OrderVO> concurrent(String a, String b) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var left = pool.submit(() -> { start.await(); return first.create(7L, request(a)); });
            var right = pool.submit(() -> { start.await(); return second.create(7L, request(b)); });
            start.countDown();
            var results = new ArrayList<OrderVO>();
            for (var call : List.of(left, right)) {
                try { results.add(call.get(15, TimeUnit.SECONDS)); }
                catch (ExecutionException e) {
                    assertInstanceOf(BusinessException.class, e.getCause());
                }
            }
            return results;
        } finally { pool.shutdownNow(); }
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private OrderCreateDTO request(String id) {
        var dto = new OrderCreateDTO();
        dto.setRequestId(id);
        dto.setAddressId(1L);
        return dto;
    }
}
