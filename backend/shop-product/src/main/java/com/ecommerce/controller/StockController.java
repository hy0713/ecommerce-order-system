package com.ecommerce.controller;

import com.ecommerce.common.feign.StockDeductDTO;
import com.ecommerce.common.feign.StockDeductResult;
import com.ecommerce.common.feign.StockRestoreDTO;
import com.ecommerce.common.result.Result;
import com.ecommerce.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "库存管理（内部）")
@RestController
@RequestMapping("/api/internal/stock")
public class StockController {

    private final ProductService productService;

    public StockController(ProductService productService) {
        this.productService = productService;
    }

    @Operation(summary = "扣减库存（数据库行锁事务）")
    @PostMapping("/deduct")
    public Result<StockDeductResult> deductStock(@Validated @RequestBody StockDeductDTO dto) {
        return Result.success(productService.deductStock(dto));
    }

    @Operation(summary = "回补库存")
    @PostMapping("/restore")
    public Result<Void> restoreStock(@Validated @RequestBody StockRestoreDTO dto) {
        productService.restoreStock(dto);
        return Result.success();
    }
}
