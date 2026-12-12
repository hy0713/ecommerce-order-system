package com.ecommerce.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ecommerce.order.entity.ShoppingCart;
import org.apache.ibatis.annotations.*;
import java.util.List;

public interface ShoppingCartMapper extends BaseMapper<ShoppingCart> {
    @Select("SELECT * FROM shopping_cart WHERE user_id=#{userId} AND selected=1 ORDER BY id FOR UPDATE")
    List<ShoppingCart> lockSelected(@Param("userId") Long userId);
}
