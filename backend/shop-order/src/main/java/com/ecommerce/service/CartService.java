package com.ecommerce.service;

import com.ecommerce.order.dto.CartAddDTO;
import com.ecommerce.order.entity.ShoppingCart;
import com.ecommerce.order.vo.CartItemVO;

import java.util.List;

public interface CartService {

    void add(Long userId, CartAddDTO cartAddDTO);

    void updateQuantity(Long userId, Long cartItemId, Integer quantity);

    void delete(Long userId, Long cartItemId);

    void selectAll(Long userId, boolean selected);

    void selectOne(Long userId, Long cartItemId, boolean selected);

    List<CartItemVO> list(Long userId);

    List<ShoppingCart> listSelected(Long userId);
}
