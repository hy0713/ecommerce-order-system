package com.ecommerce.service;

import com.ecommerce.product.dto.CategoryDTO;
import com.ecommerce.product.vo.CategoryVO;

import java.util.List;

public interface CategoryService {

    List<CategoryVO> tree();

    Long add(CategoryDTO categoryDTO);

    void update(Long id, CategoryDTO categoryDTO);

    void delete(Long id);
}
