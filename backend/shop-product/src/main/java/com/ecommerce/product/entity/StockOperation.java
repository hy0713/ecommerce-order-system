package com.ecommerce.product.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;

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
