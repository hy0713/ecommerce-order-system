package com.ecommerce.product.dto;

import lombok.Data;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

@Data
public class CategoryDTO {

    @NotBlank(message = "分类名称不能为空")
    @Size(max = 64, message = "分类名称长度不能超过 64 位")
    private String name;

    private Long parentId;

    private Integer sort;

    @Min(value = 0, message = "分类状态参数错误")
    @Max(value = 1, message = "分类状态参数错误")
    private Integer status;
}
