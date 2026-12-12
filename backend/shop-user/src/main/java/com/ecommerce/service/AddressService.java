package com.ecommerce.service;

import com.ecommerce.user.dto.AddressDTO;
import com.ecommerce.common.entity.UserAddress;

import java.util.List;

public interface AddressService {

    List<UserAddress> list(Long userId);

    Long add(Long userId, AddressDTO addressDTO);

    void update(Long userId, Long id, AddressDTO addressDTO);

    void delete(Long userId, Long id);

    void setDefault(Long userId, Long id);

    UserAddress getOwned(Long userId, Long id);
}
