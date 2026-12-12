package com.ecommerce.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ecommerce.order.dto.OrderCreateDTO;
import com.ecommerce.order.entity.OrderMaster;
import com.ecommerce.order.entity.StockCompensation;
import com.ecommerce.order.enums.OrderStatusEnum;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.order.feign.ProductFeignClient;
import com.ecommerce.order.feign.UserFeignClient;
import com.ecommerce.order.vo.OrderVO;
import com.ecommerce.mapper.*;
import com.ecommerce.service.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.LocalDateTime;
import java.util.Map;
import static com.ecommerce.order.enums.OrderStatusEnum.*;
import static com.ecommerce.common.result.ResultCode.*;

@Service
public class OrderServiceImpl implements OrderService {
    private final OrderMasterMapper orders;
    private final StockCompensationService compensation;
    private final Checkout checkout;
    private final OrderQueries queries;

    public OrderServiceImpl(OrderMasterMapper orders, OrderDetailMapper lines, ShoppingCartMapper carts,
            CartService cart, ProductFeignClient products, UserFeignClient users, RabbitTemplate mq,
            StockCompensationService compensation, CheckoutRequestMapper requests) {
        this.orders = orders;
        this.compensation = compensation;
        queries = new OrderQueries(orders,lines);
        checkout = new Checkout(orders,lines,carts,cart,products,users,mq,compensation,requests,queries);
    }

    @Transactional
    public OrderVO create(Long user, OrderCreateDTO input) {
        return checkout.create(user,input);
    }

    @Transactional
    public OrderVO pay(Long user, Long id) { return change(user,id,WAIT_PAY,PAID); }

    @Transactional
    public OrderVO ship(Long id) { return change(null,id,PAID,SHIPPED); }

    @Transactional
    public OrderVO complete(Long id) { return change(null,id,SHIPPED,FINISHED); }

    @Transactional
    public OrderVO adminCancel(Long id) { return change(null,id,WAIT_PAY,CANCELED); }

    @Transactional
    public OrderVO cancel(Long user, Long id) { return change(user,id,WAIT_PAY,CANCELED); }

    private OrderVO change(Long owner, Long id, OrderStatusEnum from, OrderStatusEnum to) {
        var order = queries.find(owner,id);
        if (order.getOrderStatus()!=from.getCode()) throw new BusinessException(ORDER_STATUS_ERROR);
        var update = Wrappers.<OrderMaster>lambdaUpdate().eq(OrderMaster::getId,id)
                .eq(OrderMaster::getOrderStatus,from.getCode()).set(OrderMaster::getOrderStatus,to.getCode());
        if (to == PAID) {
            order.setPayTime(LocalDateTime.now());
            update.set(OrderMaster::getPayTime,order.getPayTime());
        }
        if (orders.update(null, update)!=1) throw new BusinessException(ORDER_CONCURRENT_MODIFY);
        order.setOrderStatus(to.getCode());
        if (to==CANCELED) restoreAfterCommit(order.getOrderNo());
        return queries.view(order,queries.items(order.getOrderNo()));
    }

    @Transactional
    public void cancelByTimeout(String number) {
        int changed = orders.update(null,Wrappers.<OrderMaster>lambdaUpdate()
                .eq(OrderMaster::getOrderNo,number).eq(OrderMaster::getOrderStatus,WAIT_PAY.getCode())
                .set(OrderMaster::getOrderStatus,CANCELED.getCode()));
        if (changed==1) restoreAfterCommit(number);
    }

    private void restoreAfterCommit(String number) {
        var lines = queries.items(number);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            public void afterCommit() {
                for (var line : lines) compensation.restoreOrRecord(number,line.getProductId(),
                        line.getProductQuantity(),StockCompensation.BIZ_ORDER_CANCEL);
            }
        });
    }

    public OrderVO detail(Long user, Long id) {
        var order = queries.find(user,id);
        return queries.view(order,queries.items(order.getOrderNo()));
    }

    public Page<OrderVO> page(Long user, Integer status, int page, int size) {
        return queries.page(user,status,page,size);
    }

    public Map<String,Object> stats() { return queries.stats(compensation.pendingCount()); }
}
