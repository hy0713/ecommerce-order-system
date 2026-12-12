package com.ecommerce.service.impl;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ecommerce.order.dto.OrderCreateDTO;
import com.ecommerce.order.entity.OrderMaster;
import com.ecommerce.order.entity.OrderDetail;
import com.ecommerce.order.entity.ShoppingCart;
import com.ecommerce.order.entity.StockCompensation;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.common.feign.*;
import com.ecommerce.order.feign.ProductFeignClient;
import com.ecommerce.order.feign.UserFeignClient;
import com.ecommerce.common.result.Result;
import com.ecommerce.order.util.SnowflakeUtil;
import com.ecommerce.order.vo.OrderVO;
import com.ecommerce.config.RabbitMQConfig;
import com.ecommerce.mapper.*;
import com.ecommerce.service.CartService;
import com.ecommerce.service.StockCompensationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.math.BigDecimal;
import java.util.*;
import static com.ecommerce.common.result.ResultCode.*;

@Slf4j
@RequiredArgsConstructor
final class Checkout {
    private final OrderMasterMapper orders;
    private final OrderDetailMapper lines;
    private final ShoppingCartMapper carts;
    private final CartService cart;
    private final ProductFeignClient products;
    private final UserFeignClient users;
    private final RabbitTemplate mq;
    private final StockCompensationService compensation;
    private final CheckoutRequestMapper requests;
    private final OrderQueries queries;

    private <T> T required(Result<T> response) {
        if (response==null) throw new BusinessException(ERROR);
        if (!response.isSuccess()) throw new BusinessException(response.getCode(),response.getMessage());
        if (response.getData()==null) throw new BusinessException(ERROR);
        return response.getData();
    }

    private List<ShoppingCart> select(Long user, OrderCreateDTO input) {
        if (input.getBuyNowProductId()==null) {
            var selected = cart.listSelected(user);
            if (selected.isEmpty()) throw new BusinessException(CART_EMPTY);
            return selected;
        }
        var row = new ShoppingCart();
        row.setProductId(input.getBuyNowProductId());
        row.setQuantity(input.getBuyNowQuantity());
        return List.of(row);
    }

    private OrderDetail deduct(String number, ShoppingCart item) {
        var request = new StockDeductDTO();
        request.setOperationId("DEDUCT:" + number + ":" + item.getProductId());
        request.setProductId(item.getProductId());
        request.setQuantity(item.getQuantity());
        var snapshot = required(products.deductStock(request));
        if (!snapshot.isSuccess()) throw new BusinessException(snapshot.getCode(),snapshot.getMessage());
        var line = new OrderDetail();
        line.setOrderNo(number);
        line.setProductId(item.getProductId());
        line.setProductName(snapshot.getProductName());
        line.setProductPrice(snapshot.getPrice());
        line.setProductQuantity(item.getQuantity());
        return line;
    }

    private void schedule(String number) {
        try {
            mq.convertAndSend(RabbitMQConfig.ORDER_EXCHANGE, RabbitMQConfig.WAIT_ROUTING_KEY, number);
        } catch (RuntimeException failure) {
            log.warn("超时消息投递失败，定时扫描将接管 {}", number, failure);
        }
    }

    OrderVO create(Long user, OrderCreateDTO input) {
        String key = input.getRequestId();
        String hash = DigestUtil.sha256Hex(input.getAddressId()+"|"+input.getBuyNowProductId()+"|"+input.getBuyNowQuantity());
        requests.reserve(user,key,hash);
        var ticket = requests.lock(user,key);
        if (!hash.equals(ticket.getRequestHash())) throw new BusinessException(DATA_CONFLICT);
        if (ticket.getOrderId()!=null) {
            var saved = queries.find(user,ticket.getOrderId());
            return queries.view(saved,queries.items(saved.getOrderNo()));
        }

        var address = required(users.getAddress(input.getAddressId()));
        var selected = select(user,input);
        String number = SnowflakeUtil.nextIdStr();
        var order = new OrderMaster();
        order.setOrderNo(number);
        order.setUserId(user);
        order.setOrderStatus(0);
        order.setReceiverName(address.getReceiverName());
        order.setReceiverPhone(address.getReceiverPhone());
        order.setReceiverAddress(address.getAddress());
        List<OrderDetail> reserved = new ArrayList<>();
        try {
            for (var item : selected) reserved.add(deduct(number,item));
            order.setTotalAmount(reserved.stream()
                    .map(i -> i.getProductPrice().multiply(BigDecimal.valueOf(i.getProductQuantity())))
                    .reduce(BigDecimal.ZERO,BigDecimal::add));
            orders.insert(order);
            reserved.forEach(lines::insert);
            if (input.getBuyNowProductId()==null) {
                carts.delete(Wrappers.<ShoppingCart>lambdaQuery().eq(ShoppingCart::getUserId,user)
                        .in(ShoppingCart::getId,selected.stream().map(ShoppingCart::getId).toList()));
            }
            requests.complete(user,key,order.getId());
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                public void afterCommit() { schedule(number); }
                public void afterCompletion(int status) {
                    if (status==STATUS_ROLLED_BACK) restore(number,reserved);
                }
            });
            return queries.view(order,queries.items(number));
        } catch (RuntimeException failure) {
            restore(number,reserved);
            throw failure;
        }
    }

    private void restore(String number, List<OrderDetail> reserved) {
        for (var line : reserved) {
            compensation.restoreOrRecord(number,line.getProductId(),line.getProductQuantity(),
                    StockCompensation.BIZ_CREATE_FAIL);
        }
        reserved.clear();
    }
}
