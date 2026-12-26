package com.ecommerce.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ecommerce.product.entity.ProductInfo;
import org.apache.ibatis.annotations.Param;

public interface ProductInfoMapper extends BaseMapper<ProductInfo> {

    int deductStock(@Param("productId") Long productId,
                    @Param("quantity") Integer quantity);

    int restoreStock(@Param("productId") Long productId, @Param("quantity") Integer quantity);

    ProductInfo selectByIdForUpdate(@Param("id") Long id);

    boolean hasUnpaidOrder(@Param("id") Long id);

    boolean hasUnsettledDeduction(@Param("id") Long id);
}
