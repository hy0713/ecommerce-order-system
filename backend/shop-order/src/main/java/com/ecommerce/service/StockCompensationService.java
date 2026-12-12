package com.ecommerce.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ecommerce.common.feign.StockRestoreDTO;
import com.ecommerce.mapper.StockCompensationMapper;
import com.ecommerce.order.entity.StockCompensation;
import com.ecommerce.order.feign.ProductFeignClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.Optional;
import static com.ecommerce.order.entity.StockCompensation.*;

@Service
@Slf4j
public class StockCompensationService {
    private final StockCompensationMapper tasks;
    private final ProductFeignClient products;
    private final StockCompensationRecorder recorder;
    private final TransactionTemplate attempt;

    public StockCompensationService(StockCompensationMapper tasks, ProductFeignClient products,
            StockCompensationRecorder recorder, PlatformTransactionManager manager) {
        this.tasks = tasks;
        this.products = products;
        this.recorder = recorder;
        attempt = new TransactionTemplate(manager);
        attempt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // The initial request and every retry share one product-side idempotency key.
    private Optional<String> restore(String order, Long product, int quantity, String reason) {
        var request = new StockRestoreDTO();
        request.setProductId(product);
        request.setQuantity(quantity);
        request.setOperationId(reason + ":" + order + ":" + product);
        try {
            var response = products.restoreStock(request);
            if (response != null && response.isSuccess()) return Optional.empty();
            String message = response == null ? "商品服务未响应" : response.getMessage();
            return Optional.of(message == null ? "回补失败" : message);
        } catch (RuntimeException failure) {
            return Optional.of(failure.getClass().getSimpleName());
        }
    }

    public void restoreOrRecord(String order, Long product, Integer quantity, String reason) {
        if (product == null || quantity == null || quantity <= 0) throw new IllegalArgumentException("库存参数错误");
        restore(order, product, quantity, reason)
                .ifPresent(error -> recorder.record(order,product,quantity,reason,error));
    }

    public long pendingCount() {
        return tasks.selectCount(Wrappers.<StockCompensation>lambdaQuery()
                .eq(StockCompensation::getStatus,STATUS_PENDING));
    }

    private boolean retry(StockCompensation candidate) {
        var row = tasks.selectPendingForUpdate(candidate.getId(), candidate.getRetryCount());
        if (row == null) return false;
        var error = restore(row.getOrderNo(),row.getProductId(),row.getQuantity(),row.getBizType());
        var update = Wrappers.<StockCompensation>lambdaUpdate()
                .eq(StockCompensation::getId,row.getId()).eq(StockCompensation::getStatus,STATUS_PENDING);
        if (error.isPresent()) {
            String text = error.get();
            update.set(StockCompensation::getRetryCount,row.getRetryCount()+1)
                    .set(StockCompensation::getLastError,text.substring(0,Math.min(text.length(),240)));
        } else {
            update.set(StockCompensation::getStatus,STATUS_DONE).set(StockCompensation::getLastError,null);
        }
        if (tasks.update(null,update)!=1) throw new IllegalStateException("补偿记录发生变化");
        return error.isEmpty();
    }

    public int retryPending(int batchSize) {
        var candidates = tasks.selectList(Wrappers.<StockCompensation>lambdaQuery()
                .select(StockCompensation::getId,StockCompensation::getRetryCount)
                .eq(StockCompensation::getStatus,STATUS_PENDING).lt(StockCompensation::getRetryCount,10)
                .orderByAsc(StockCompensation::getCreateTime).last("LIMIT " + Math.max(1,batchSize)));
        int succeeded = 0;
        for (var row : candidates) {
            try {
                if (Boolean.TRUE.equals(attempt.execute(tx -> retry(row)))) succeeded++;
            } catch (RuntimeException failure) {
                log.error("补偿事务失败 id={}",row.getId(),failure);
            }
        }
        return succeeded;
    }
}
