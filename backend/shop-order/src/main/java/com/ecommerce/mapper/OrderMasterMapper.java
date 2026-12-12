package com.ecommerce.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ecommerce.order.entity.OrderMaster;
import com.ecommerce.order.vo.OrderTrendPoint;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface OrderMasterMapper extends BaseMapper<OrderMaster> {
    @Select("""
        SELECT CAST(create_time AS DATE) AS sale_day, SUM(total_amount) AS amount
          FROM order_master
         WHERE order_status <> 4 AND create_time >= #{since}
         GROUP BY CAST(create_time AS DATE)
        """)
    List<OrderTrendPoint> salesTrend(@Param("since") LocalDateTime since);

    @Select("""
        SELECT order_status, COUNT(*) AS order_count, SUM(total_amount) AS amount,
               SUM(CASE WHEN create_time >= #{today} THEN 1 ELSE 0 END) AS today_count,
               SUM(CASE WHEN create_time >= #{today} THEN total_amount ELSE 0 END) AS today_amount
          FROM order_master GROUP BY order_status
        """)
    List<Summary> summarize(@Param("today") LocalDateTime today);

    @Data
    class Summary {
        private int orderStatus;
        private long orderCount;
        private long todayCount;
        private BigDecimal amount;
        private BigDecimal todayAmount;
    }
}
