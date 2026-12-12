package com.ecommerce.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ecommerce.order.dto.OrderCreateDTO;
import com.ecommerce.order.vo.OrderVO;

public interface OrderService {

    OrderVO create(Long userId, OrderCreateDTO orderCreateDTO);

    OrderVO pay(Long userId, Long orderId);

    OrderVO cancel(Long userId, Long orderId);

    OrderVO ship(Long orderId);

    OrderVO complete(Long orderId);

    Page<OrderVO> page(Long userId, Integer orderStatus, int pageNum, int pageSize);

    OrderVO detail(Long userId, Long orderId);

    void cancelByTimeout(String orderNo);

    OrderVO adminCancel(Long orderId);

    java.util.Map<String, Object> stats();
}
