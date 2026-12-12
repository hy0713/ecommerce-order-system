package com.ecommerce.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ecommerce.order.entity.StockCompensation;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface StockCompensationMapper extends BaseMapper<StockCompensation> {
    @Select("SELECT * FROM stock_compensation WHERE id = #{id} AND status = 0 "
            + "AND retry_count = #{retryCount} AND retry_count < 10 FOR UPDATE SKIP LOCKED")
    StockCompensation selectPendingForUpdate(@Param("id") Long id, @Param("retryCount") Integer retryCount);
}
