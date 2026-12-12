package com.ecommerce.service.impl;

import com.ecommerce.product.entity.ProductInfo;
import com.ecommerce.product.entity.StockOperation;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.common.feign.*;
import com.ecommerce.common.result.ResultCode;
import com.ecommerce.mapper.ProductInfoMapper;
import com.ecommerce.mapper.StockOperationMapper;
import lombok.RequiredArgsConstructor;
import java.util.function.Consumer;
import static com.ecommerce.common.result.ResultCode.*;

// Called inside the product transaction. Lock first so a concurrent replay sees the ledger entry.
@RequiredArgsConstructor
final class Inventory {
    private final ProductInfoMapper products;
    private final StockOperationMapper ledger;
    private final Consumer<Long> invalidate;

    private StockOperation replay(String key, Long product, int quantity, String action) {
        StockOperation entry = ledger.selectById(key);
        if (entry != null && (!action.equals(entry.getOperationType())
                || !product.equals(entry.getProductId()) || entry.getQuantity()!=quantity)) {
            throw new BusinessException(PARAM_ERROR, "库存请求号与原操作不一致");
        }
        return entry;
    }

    private void record(String key, ProductInfo product, int quantity, String action) {
        var entry = new StockOperation();
        entry.setOperationId(key);
        entry.setOperationType(action);
        entry.setQuantity(quantity);
        entry.setProductId(product.getId());
        entry.setProductName(product.getName());
        entry.setPrice(product.getPrice());
        ledger.insert(entry);
        invalidate.accept(product.getId());
    }

    private StockDeductResult failed(ResultCode code) {
        return StockDeductResult.fail(code.getCode(), code.getMessage());
    }

    StockDeductResult deduct(StockDeductDTO input) {
        var id = input.getProductId();
        var key = input.getOperationId();
        if (input.getQuantity()==null || input.getQuantity()<1) return failed(PARAM_ERROR);
        int n = input.getQuantity();
        var row = products.selectByIdForUpdate(id);
        if (row == null) return failed(PRODUCT_NOT_FOUND);
        var previous = replay(key, id, n, "DEDUCT");
        if (previous != null) return StockDeductResult.ok(previous.getProductName(), previous.getPrice());
        if (row.getStatus()!=1) return failed(PRODUCT_OFF_SHELF);
        if (row.getStock()<n) return failed(STOCK_NOT_ENOUGH);
        if (products.deductStock(id,n)!=1) return failed(STOCK_CONFLICT);
        record(key, row, n, "DEDUCT");
        return StockDeductResult.ok(row.getName(), row.getPrice());
    }

    void restore(StockRestoreDTO input) {
        var id = input.getProductId();
        var key = input.getOperationId();
        int n = input.getQuantity();
        if (n<=0) throw new BusinessException(PARAM_ERROR);
        var row = products.selectByIdForUpdate(id);
        if (row == null) throw new BusinessException(PRODUCT_NOT_FOUND);
        if (replay(key, id, n, "RESTORE") != null) return;
        if (products.restoreStock(id,n)!=1) throw new BusinessException(STOCK_CONFLICT);
        record(key, row, n, "RESTORE");
    }
}
