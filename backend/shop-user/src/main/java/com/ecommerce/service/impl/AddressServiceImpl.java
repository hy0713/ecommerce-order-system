package com.ecommerce.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ecommerce.user.dto.AddressDTO;
import com.ecommerce.common.entity.UserAddress;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.mapper.UserAddressMapper;
import com.ecommerce.mapper.UserMapper;
import com.ecommerce.service.AddressService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import static com.ecommerce.common.result.ResultCode.*;

@Service
@RequiredArgsConstructor
public class AddressServiceImpl implements AddressService {
    private final UserAddressMapper addresses;
    private final UserMapper users;

    public List<UserAddress> list(Long owner) {
        return addresses.selectList(Wrappers.<UserAddress>lambdaQuery().eq(UserAddress::getUserId, owner)
                .orderByDesc(UserAddress::getIsDefault).orderByDesc(UserAddress::getId));
    }

    public UserAddress getOwned(Long owner, Long id) {
        UserAddress address = addresses.selectById(id);
        if (address == null || !owner.equals(address.getUserId())) throw new BusinessException(ADDRESS_NOT_FOUND);
        return address;
    }

    // The user row also exists when the address book is empty.
    private void lock(Long owner) {
        if (users.lockById(owner) == null) throw new BusinessException(UNAUTHORIZED);
    }

    private void clearDefault(Long owner) {
        addresses.update(null, Wrappers.<UserAddress>lambdaUpdate().eq(UserAddress::getUserId, owner)
                .eq(UserAddress::getIsDefault, 1).set(UserAddress::getIsDefault, 0));
    }

    private void fill(UserAddress row, AddressDTO input) {
        row.setReceiverName(input.getReceiverName());
        row.setReceiverPhone(input.getReceiverPhone());
        row.setAddress(input.getAddress());
        boolean becameDefault = row.getId() == null || row.getIsDefault() != 1;
        if (Integer.valueOf(1).equals(input.getIsDefault())) row.setIsDefault(1);
        if (becameDefault && row.getIsDefault() == 1) clearDefault(row.getUserId());
    }

    @Transactional
    public Long add(Long owner, AddressDTO input) {
        lock(owner);
        UserAddress row = new UserAddress();
        row.setUserId(owner);
        row.setIsDefault(addresses.selectCount(Wrappers.<UserAddress>lambdaQuery()
                .eq(UserAddress::getUserId, owner)) == 0 ? 1 : 0);
        fill(row, input);
        addresses.insert(row);
        return row.getId();
    }

    @Transactional
    public void update(Long owner, Long id, AddressDTO input) {
        lock(owner);
        UserAddress row = getOwned(owner, id);
        fill(row, input);
        addresses.updateById(row);
    }

    @Transactional
    public void setDefault(Long owner, Long id) {
        lock(owner);
        getOwned(owner, id);
        clearDefault(owner);
        addresses.update(null, Wrappers.<UserAddress>lambdaUpdate().eq(UserAddress::getId, id)
                .set(UserAddress::getIsDefault, 1));
    }

    @Transactional
    public void delete(Long owner, Long id) {
        lock(owner);
        UserAddress removed = getOwned(owner, id);
        addresses.deleteById(id);
        if (removed.getIsDefault() != 1) return;
        UserAddress next = addresses.selectOne(Wrappers.<UserAddress>lambdaQuery()
                .eq(UserAddress::getUserId, owner).orderByDesc(UserAddress::getId).last("LIMIT 1"));
        if (next != null) {
            next.setIsDefault(1);
            addresses.updateById(next);
        }
    }
}
