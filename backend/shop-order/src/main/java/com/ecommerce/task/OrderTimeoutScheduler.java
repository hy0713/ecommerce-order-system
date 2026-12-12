package com.ecommerce.task;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ecommerce.mapper.OrderMasterMapper;
import com.ecommerce.order.entity.OrderMaster;
import com.ecommerce.order.enums.OrderStatusEnum;
import com.ecommerce.service.OrderService;
import com.ecommerce.service.StockCompensationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;

@Component
@Slf4j
@RequiredArgsConstructor
public class OrderTimeoutScheduler {
    private final OrderMasterMapper orders;
    private final OrderService workflow;
    private final StockCompensationService recovery;
    @Value("${ecommerce.order.expire-minutes:30}")
    private double minutes;

    @Scheduled(fixedDelay = 30000)
    public void expire() {
        var deadline = LocalDateTime.now().minusSeconds(Math.max(1,Math.round(minutes*60)));
        var overdue = orders.selectList(Wrappers.<OrderMaster>lambdaQuery()
                .select(OrderMaster::getOrderNo)
                .eq(OrderMaster::getOrderStatus, OrderStatusEnum.WAIT_PAY.getCode())
                .lt(OrderMaster::getCreateTime,deadline)
                .orderByAsc(OrderMaster::getCreateTime).last("LIMIT 200"));
        for (var row : overdue) {
            try {
                workflow.cancelByTimeout(row.getOrderNo());
            } catch (RuntimeException failure) {
                log.error("超时取消失败 order={}",row.getOrderNo(),failure);
            }
        }
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 30000)
    public void retry() {
        recovery.retryPending(100);
    }
}
