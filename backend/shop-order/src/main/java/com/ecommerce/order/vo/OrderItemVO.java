package com.ecommerce.order.vo;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

@Data
public class OrderItemVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long productId;

    private String productName;

    private BigDecimal productPrice;

    private Integer productQuantity;

    public BigDecimal getSubtotal() {
        if (productPrice == null || productQuantity == null) {
            return BigDecimal.ZERO;
        }
        return productPrice.multiply(BigDecimal.valueOf(productQuantity));
    }
}
