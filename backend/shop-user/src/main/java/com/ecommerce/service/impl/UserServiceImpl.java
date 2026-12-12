package com.ecommerce.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ecommerce.user.dto.LoginDTO;
import com.ecommerce.user.dto.RegisterDTO;
import com.ecommerce.user.entity.User;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.common.feign.TokenValidateResult;
import org.springframework.data.redis.core.StringRedisTemplate;
import com.ecommerce.user.vo.LoginVO;
import com.ecommerce.user.vo.UserVO;
import com.ecommerce.mapper.UserMapper;
import com.ecommerce.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import java.util.concurrent.TimeUnit;
import static com.ecommerce.common.constant.RedisKeyConstant.*;
import static com.ecommerce.common.result.ResultCode.*;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {
    private final UserMapper users;
    private final Sessions sessions;
    private final StringRedisTemplate redis;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    public void register(RegisterDTO input) {
        User account = new User();
        account.setUsername(input.getUsername());
        account.setPhone(input.getPhone());
        account.setPassword(passwords.encode(input.getPassword()));
        account.setStatus(1);
        account.setRole("USER");
        try {
            users.insert(account);
        } catch (DuplicateKeyException duplicate) {
            throw new BusinessException(USERNAME_EXISTS);
        }
    }

    public LoginVO login(LoginDTO input) {
        User account = users.selectOne(Wrappers.<User>lambdaQuery().eq(User::getUsername, input.getUsername()));
        if (account == null || !passwords.matches(input.getPassword(), account.getPassword())) {
            throw new BusinessException(LOGIN_FAILED);
        }
        if (!Integer.valueOf(1).equals(account.getStatus())) throw new BusinessException(USER_DISABLED);
        String token = sessions.issue(account);
        redis.opsForValue().set(TOKEN_PREFIX + token, account.getId().toString(), TOKEN_EXPIRE_SECONDS, TimeUnit.SECONDS);
        return new LoginVO(token, BeanUtil.copyProperties(account, UserVO.class));
    }

    public TokenValidateResult validateToken(String token) {
        var identity = sessions.read(token);
        if (identity.isValid() && !identity.getUserId().toString().equals(redis.opsForValue().get(TOKEN_PREFIX + token))) {
            return new TokenValidateResult();
        }
        return identity;
    }

    public void logout(String token) {
        redis.delete(TOKEN_PREFIX + token);
    }

    public UserVO getUserInfo(Long userId) {
        User account = users.selectById(userId);
        if (account == null) throw new BusinessException(UNAUTHORIZED);
        return BeanUtil.copyProperties(account, UserVO.class);
    }
}
