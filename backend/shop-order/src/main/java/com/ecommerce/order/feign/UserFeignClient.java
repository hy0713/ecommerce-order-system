package com.ecommerce.order.feign;

import com.ecommerce.common.entity.UserAddress;
import com.ecommerce.common.result.Result;
import com.ecommerce.common.feign.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "shop-user", path = "/api/user")
public interface UserFeignClient {

    @GetMapping("/address/{id}")
    Result<UserAddress> getAddress(@PathVariable("id") Long id);
}
