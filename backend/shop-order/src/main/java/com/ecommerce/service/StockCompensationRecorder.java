package com.ecommerce.service;

import com.ecommerce.order.entity.StockCompensation;
import com.ecommerce.mapper.StockCompensationMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class StockCompensationRecorder {

    private static final int MAX_ERROR_LENGTH = 240;

    private final StockCompensationMapper compensationMapper;

    public StockCompensationRecorder(StockCompensationMapper compensationMapper) {
        this.compensationMapper = compensationMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void record(String orderNo, Long productId, Integer quantity, String bizType, String error) {
        StockCompensation entity = new StockCompensation();
        entity.setOrderNo(orderNo);
        entity.setProductId(productId);
        entity.setQuantity(quantity);
        entity.setBizType(bizType);
        entity.setStatus(StockCompensation.STATUS_PENDING);
        entity.setRetryCount(0);
        entity.setLastError(truncate(error));
        try {
            compensationMapper.insert(entity);
            log.warn("已登记库存补偿任务：orderNo={}, productId={}, bizType={}, error={}",
                    orderNo, productId, bizType, error);
        } catch (DuplicateKeyException e) {
            log.info("库存补偿任务已存在，跳过重复登记：orderNo={}, productId={}, bizType={}",
                    orderNo, productId, bizType);
        }
    }

    private String truncate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() > MAX_ERROR_LENGTH ? text.substring(0, MAX_ERROR_LENGTH) : text;
    }
}
