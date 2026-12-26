package com.ecommerce.common.vo;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class ProductVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long categoryId;

    private String categoryName;

    private String name;

    private BigDecimal price;

    private Integer stock;

    private Integer version;

    private String description;

    private String icon;

    private Integer status;

    private LocalDateTime createTime;
}
