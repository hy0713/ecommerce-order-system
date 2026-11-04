package com.ecommerce.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ecommerce.common.entity.OrderMaster;
import com.ecommerce.common.vo.OrderTrendPoint;
import org.apache.ibatis.annotations.*;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单主表 Mapper
 */
public interface OrderMasterMapper extends BaseMapper<OrderMaster> {
    @Select("SELECT CAST(create_time AS DATE) AS sale_day, SUM(total_amount) AS amount FROM order_master "
            + "WHERE order_status <> 4 AND create_time >= #{since} "
            + "GROUP BY CAST(create_time AS DATE) ORDER BY sale_day")
    List<OrderTrendPoint> salesTrend(@Param("since") LocalDateTime since);

    @Select("SELECT order_status, COUNT(*) AS order_count FROM order_master GROUP BY order_status")
    List<StatusCount> statusCounts();

    @Data
    class StatusCount {
        private Integer orderStatus;
        private Long orderCount;
    }
}
