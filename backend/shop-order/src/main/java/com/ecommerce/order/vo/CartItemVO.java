package com.ecommerce.order.vo;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

@Data
public class CartItemVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long productId;

    private String productName;

    private BigDecimal productPrice;

    private String productIcon;

    private Integer quantity;

    private Integer selected;

    private Integer stock;

    private Integer productStatus;

    private Boolean invalid;
}
