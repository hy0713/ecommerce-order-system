package com.ecommerce.order.vo;

import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class OrderTrendPoint {
    private LocalDate saleDay;
    private BigDecimal amount;
}
