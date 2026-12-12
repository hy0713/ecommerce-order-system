package com.ecommerce.service;

import com.ecommerce.user.dto.LoginDTO;
import com.ecommerce.user.dto.RegisterDTO;
import com.ecommerce.common.feign.TokenValidateResult;
import com.ecommerce.user.vo.LoginVO;
import com.ecommerce.user.vo.UserVO;

public interface UserService {

    void register(RegisterDTO registerDTO);

    LoginVO login(LoginDTO loginDTO);

    UserVO getUserInfo(Long userId);

    void logout(String token);

    TokenValidateResult validateToken(String token);
}
