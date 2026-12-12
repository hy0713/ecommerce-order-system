package com.ecommerce.common.feign;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

@Data
public class StockDeductResult implements Serializable {

    private static final long serialVersionUID = 1L;

    private boolean success;

    private int code;

    private String message;

    private String productName;

    private BigDecimal price;

    public static StockDeductResult ok(String productName, BigDecimal price) {
        StockDeductResult result = new StockDeductResult();
        result.setSuccess(true);
        result.setCode(200);
        result.setProductName(productName);
        result.setPrice(price);
        return result;
    }

    public static StockDeductResult fail(int code, String message) {
        StockDeductResult result = new StockDeductResult();
        result.setSuccess(false);
        result.setCode(code);
        result.setMessage(message);
        return result;
    }
}
