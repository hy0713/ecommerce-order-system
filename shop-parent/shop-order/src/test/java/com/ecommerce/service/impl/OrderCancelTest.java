package com.ecommerce.service.impl;

import com.ecommerce.common.entity.OrderDetail;
import com.ecommerce.common.entity.OrderMaster;
import com.ecommerce.common.entity.StockCompensation;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.common.feign.ProductFeignClient;
import com.ecommerce.common.feign.UserFeignClient;
import com.ecommerce.mapper.OrderDetailMapper;
import com.ecommerce.mapper.OrderMasterMapper;
import com.ecommerce.mapper.ShoppingCartMapper;
import com.ecommerce.service.CartService;
import com.ecommerce.service.StockCompensationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OrderCancelTest {
    private OrderMasterMapper master;
    private StockCompensationService compensation;
    private OrderServiceImpl service;

    @BeforeEach
    void setUp() {
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new org.apache.ibatis.builder.MapperBuilderAssistant(
                        new com.baomidou.mybatisplus.core.MybatisConfiguration(), "test"), OrderMaster.class);
        master = mock(OrderMasterMapper.class);
        var details = mock(OrderDetailMapper.class);
        compensation = mock(StockCompensationService.class);
        service = new OrderServiceImpl(master, details, mock(ShoppingCartMapper.class), mock(CartService.class),
                mock(ProductFeignClient.class), mock(UserFeignClient.class), mock(RabbitTemplate.class), compensation, mock(com.ecommerce.mapper.CheckoutRequestMapper.class));
        var order = new OrderMaster();
        order.setId(1L);
        order.setOrderNo("order-1");
        order.setUserId(7L);
        order.setOrderStatus(0);
        when(master.selectById(1L)).thenReturn(order);
        when(master.update(isNull(), any())).thenReturn(1);
        var item = new OrderDetail();
        item.setProductId(101L);
        item.setProductQuantity(2);
        when(details.selectList(any())).thenReturn(List.of(item));
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void clearTransaction() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void bothEntrypointsDeferStockRestoreUntilCommit(boolean admin) {
        var order = admin ? service.adminCancel(1L) : service.cancel(7L, 1L);
        assertEquals(4, order.getOrderStatus());
        verifyNoInteractions(compensation);
        var callbacks = TransactionSynchronizationManager.getSynchronizations();
        assertEquals(1, callbacks.size());
        callbacks.get(0).afterCommit();
        verify(compensation).restoreOrRecord("order-1", 101L, 2, StockCompensation.BIZ_ORDER_CANCEL);
    }

    @Test
    void userCannotCancelAnotherUsersOrder() {
        assertThrows(BusinessException.class, () -> service.cancel(8L, 1L));
        verify(master, never()).update(isNull(), any());
        verifyNoInteractions(compensation);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void lostStatusRaceDoesNotRestoreStock(boolean admin) {
        when(master.update(isNull(), any())).thenReturn(0);
        assertThrows(BusinessException.class, () -> {
            if (admin) service.adminCancel(1L);
            else service.cancel(7L, 1L);
        });
        assertTrue(TransactionSynchronizationManager.getSynchronizations().isEmpty());
        verifyNoInteractions(compensation);
    }
}
