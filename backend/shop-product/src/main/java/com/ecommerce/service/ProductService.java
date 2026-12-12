package com.ecommerce.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ecommerce.product.dto.ProductDTO;
import com.ecommerce.product.dto.ProductQueryDTO;
import com.ecommerce.common.feign.StockDeductDTO;
import com.ecommerce.common.feign.StockRestoreDTO;
import com.ecommerce.common.feign.StockDeductResult;
import com.ecommerce.common.vo.ProductVO;

import java.util.List;

public interface ProductService {

    Page<ProductVO> page(ProductQueryDTO queryDTO);

    ProductVO detail(Long id);

    ProductVO detailFresh(Long id);

    List<ProductVO> listByIds(List<Long> ids);

    Long add(ProductDTO productDTO);

    void update(Long id, ProductDTO productDTO);

    void updateStatus(Long id, Integer status);

    void delete(Long id);

    StockDeductResult deductStock(StockDeductDTO dto);

    void restoreStock(StockRestoreDTO dto);
}
