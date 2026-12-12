package com.ecommerce.order.feign;

import com.ecommerce.common.result.Result;
import com.ecommerce.common.feign.*;
import com.ecommerce.common.vo.ProductVO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "shop-product")
public interface ProductFeignClient {

    @GetMapping("/api/product/{id}/fresh")
    Result<ProductVO> getById(@PathVariable("id") Long id);

    @GetMapping("/api/product/ids")
    Result<List<ProductVO>> listByIds(@RequestParam("ids") String ids);

    @PostMapping("/api/internal/stock/deduct")
    Result<StockDeductResult> deductStock(@RequestBody StockDeductDTO dto);

    @PostMapping("/api/internal/stock/restore")
    Result<Void> restoreStock(@RequestBody StockRestoreDTO dto);
}
