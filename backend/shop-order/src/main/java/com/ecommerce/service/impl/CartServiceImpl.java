package com.ecommerce.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ecommerce.order.dto.CartAddDTO;
import com.ecommerce.order.entity.ShoppingCart;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.order.feign.ProductFeignClient;
import com.ecommerce.order.vo.CartItemVO;
import com.ecommerce.common.vo.ProductVO;
import com.ecommerce.mapper.ShoppingCartMapper;
import com.ecommerce.service.CartService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.stream.Collectors;
import static com.ecommerce.common.result.ResultCode.*;

@Service
@RequiredArgsConstructor
public class CartServiceImpl implements CartService {
    private final ShoppingCartMapper carts;
    private final ProductFeignClient products;

    private ProductVO current(Long productId) {
        var response = products.getById(productId);
        if (!response.isSuccess()) throw new BusinessException(response.getCode(), response.getMessage());
        ProductVO product = response.getData();
        if (product == null) throw new BusinessException(PRODUCT_NOT_FOUND);
        if (product.getStatus()!=1) throw new BusinessException(PRODUCT_OFF_SHELF);
        return product;
    }

    private void quantity(ShoppingCart row, ProductVO product, int n) {
        if (n < 1 || n > 999) throw new BusinessException(PARAM_ERROR, "购买数量须在 1 至 999 之间");
        if (n > product.getStock()) throw new BusinessException(STOCK_NOT_ENOUGH);
        row.setQuantity(n);
    }

    @Transactional
    public void add(Long user, CartAddDTO input) {
        ProductVO product = current(input.getProductId());
        var row = carts.selectOne(Wrappers.<ShoppingCart>lambdaQuery()
                .eq(ShoppingCart::getUserId, user).eq(ShoppingCart::getProductId, input.getProductId())
                .last("FOR UPDATE"));
        if (row == null) {
            row = new ShoppingCart();
            row.setUserId(user);
            row.setProductId(input.getProductId());
            row.setSelected(1);
            quantity(row, product, input.getQuantity());
            carts.insert(row);
        } else {
            quantity(row, product, row.getQuantity() + input.getQuantity());
            carts.updateById(row);
        }
    }

    private ShoppingCart require(Long user, Long id) {
        var row = carts.selectById(id);
        if (row == null || !user.equals(row.getUserId())) throw new BusinessException(CART_ITEM_NOT_FOUND);
        return row;
    }

    public void updateQuantity(Long user, Long id, Integer n) {
        var row = require(user, id);
        quantity(row, current(row.getProductId()), n);
        int changed = carts.update(null, Wrappers.<ShoppingCart>lambdaUpdate().eq(ShoppingCart::getId,id)
                .eq(ShoppingCart::getUserId,user).set(ShoppingCart::getQuantity,n));
        if (changed==0) throw new BusinessException(CART_ITEM_NOT_FOUND);
    }

    public void delete(Long user, Long id) {
        if (carts.delete(Wrappers.<ShoppingCart>lambdaQuery()
                .eq(ShoppingCart::getId, id).eq(ShoppingCart::getUserId,user))==0)
            throw new BusinessException(CART_ITEM_NOT_FOUND);
    }

    public void selectAll(Long user, boolean selected) {
        carts.update(null, Wrappers.<ShoppingCart>lambdaUpdate()
                .eq(ShoppingCart::getUserId,user).set(ShoppingCart::getSelected,selected ? 1 : 0));
    }

    public void selectOne(Long user, Long id, boolean selected) {
        if (carts.update(null, Wrappers.<ShoppingCart>lambdaUpdate().eq(ShoppingCart::getId,id)
                .eq(ShoppingCart::getUserId,user).set(ShoppingCart::getSelected,selected ? 1 : 0))==0)
            throw new BusinessException(CART_ITEM_NOT_FOUND);
    }

    public List<ShoppingCart> listSelected(Long user) {
        return carts.lockSelected(user);
    }

    public List<CartItemVO> list(Long user) {
        var rows = carts.selectList(Wrappers.<ShoppingCart>lambdaQuery()
                .eq(ShoppingCart::getUserId,user).orderByDesc(ShoppingCart::getId));
        Map<Long, ProductVO> byId = new HashMap<>();
        for (int offset=0; offset < rows.size(); offset+=50) {
            var group = rows.subList(offset, Math.min(rows.size(), offset+50));
            String ids = group.stream().map(i -> i.getProductId().toString()).collect(Collectors.joining(","));
            var response = products.listByIds(ids);
            if (!response.isSuccess()) throw new BusinessException(response.getCode(), response.getMessage());
            response.getData().forEach(p -> byId.put(p.getId(), p));
        }
        return rows.stream().map(row -> {
            var view = BeanUtil.copyProperties(row, CartItemVO.class);
            var p = byId.get(row.getProductId());
            view.setStock(p==null ? 0 : p.getStock());
            view.setProductName(p==null ? "商品已删除" : p.getName());
            view.setProductStatus(p==null ? 0 : p.getStatus());
            view.setInvalid(view.getProductStatus()!=1 || view.getStock()<row.getQuantity());
            if (p!=null) {
                view.setProductPrice(p.getPrice());
                view.setProductIcon(p.getIcon());
            }
            return view;
        }).toList();
    }
}
