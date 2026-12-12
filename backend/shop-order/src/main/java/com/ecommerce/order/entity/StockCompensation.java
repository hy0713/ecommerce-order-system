package com.ecommerce.order.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@TableName("stock_compensation")
public class StockCompensation implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final int STATUS_PENDING = 0;

    public static final int STATUS_DONE = 1;

    public static final String BIZ_ORDER_CANCEL = "ORDER_CANCEL";

    public static final String BIZ_CREATE_FAIL = "CREATE_FAIL";

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private String orderNo;

    private Long productId;

    private Integer quantity;

    private String bizType;

    private Integer status;

    private Integer retryCount;

    private String lastError;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
