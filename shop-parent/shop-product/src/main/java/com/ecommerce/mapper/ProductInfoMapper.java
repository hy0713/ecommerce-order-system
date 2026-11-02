package com.ecommerce.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ecommerce.common.entity.ProductInfo;
import org.apache.ibatis.annotations.Param;

/**
 * 商品表 Mapper
 */
public interface ProductInfoMapper extends BaseMapper<ProductInfo> {

    /**
     * 行锁事务内扣减库存，同时递增管理端编辑使用的版本号。
     *
     * @return 受影响行数，0 表示商品不存在或库存不足
     */
    int deductStock(@Param("productId") Long productId,
                    @Param("quantity") Integer quantity);

    /**
     * 回补库存（取消订单），同时自增版本号
     */
    int restoreStock(@Param("productId") Long productId, @Param("quantity") Integer quantity);

    /**
     * 当前读并锁住商品行，锁持续到事务提交或回滚。
     */
    ProductInfo selectByIdForUpdate(@Param("id") Long id);
}
