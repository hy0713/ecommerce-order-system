package com.ecommerce.product.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class CategoryVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String name;

    private Long parentId;

    private Integer sort;

    private Integer status;

    private List<CategoryVO> children;
}
