package com.ecommerce.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ecommerce.product.dto.CategoryDTO;
import com.ecommerce.product.entity.ProductCategory;
import com.ecommerce.product.entity.ProductInfo;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.product.vo.CategoryVO;
import com.ecommerce.mapper.ProductCategoryMapper;
import com.ecommerce.mapper.ProductInfoMapper;
import com.ecommerce.service.CategoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.ecommerce.common.result.ResultCode.*;

@Service
@RequiredArgsConstructor
public class CategoryServiceImpl implements CategoryService {
    private final ProductCategoryMapper categories;
    private final ProductInfoMapper products;

    public List<CategoryVO> tree() {
        var rows = categories.selectList(Wrappers.<ProductCategory>lambdaQuery()
                .eq(ProductCategory::getStatus, 1).orderByAsc(ProductCategory::getSort)
                .orderByAsc(ProductCategory::getId));
        Map<Long,List<CategoryVO>> byParent = new HashMap<>();
        for (var row : rows) {
            var node = BeanUtil.copyProperties(row, CategoryVO.class);
            node.setChildren(byParent.computeIfAbsent(row.getId(), k -> new ArrayList<>()));
            byParent.computeIfAbsent(row.getParentId(), k -> new ArrayList<>()).add(node);
        }
        return byParent.getOrDefault(0L, List.of());
    }

    private ProductCategory require(Long id) {
        var category = categories.selectById(id);
        if (category == null) throw new BusinessException(CATEGORY_NOT_FOUND);
        return category;
    }

    private void apply(ProductCategory row, CategoryDTO input) {
        row.setName(input.getName());
        if (input.getSort() != null) row.setSort(input.getSort());
        if (input.getStatus() != null) row.setStatus(input.getStatus());
        if (input.getParentId() == null) return;
        Set<Long> visited = new HashSet<>();
        visited.add(row.getId());
        for (Long id = input.getParentId(); id != 0; id = require(id).getParentId()) {
            if (!visited.add(id)) throw new BusinessException(PARAM_ERROR, "上级分类不能是自身或子分类");
        }
        row.setParentId(input.getParentId());
    }

    @Transactional
    public Long add(CategoryDTO input) {
        var row = new ProductCategory();
        row.setParentId(0L);
        row.setSort(0);
        row.setStatus(1);
        apply(row, input);
        categories.insert(row);
        return row.getId();
    }

    @Transactional
    public void update(Long id, CategoryDTO input) {
        var row = require(id);
        apply(row, input);
        categories.updateById(row);
    }

    @Transactional
    public void delete(Long id) {
        require(id);
        if (categories.selectCount(Wrappers.<ProductCategory>lambdaQuery().eq(ProductCategory::getParentId,id)) > 0
                || products.selectCount(Wrappers.<ProductInfo>lambdaQuery().eq(ProductInfo::getCategoryId,id)) > 0) {
            throw new BusinessException(PARAM_ERROR, "请先移走子分类和商品");
        }
        categories.deleteById(id);
    }
}
