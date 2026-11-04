package com.ecommerce.common.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;

/** 与库存变更同事务提交的去重凭据，同时保存扣减返回的价格快照。 */
@Data
@TableName("stock_operation")
public class StockOperation {
    @TableId(type = IdType.INPUT)
    private String operationId;
    private Long productId;
    private Integer quantity;
    private String operationType;
    private String productName;
    private BigDecimal price;
}
