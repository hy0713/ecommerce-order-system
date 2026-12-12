package com.ecommerce.order.interceptor;

import cn.hutool.core.util.StrUtil;
import com.ecommerce.common.constant.AuthConstant;
import com.ecommerce.common.util.UserContext;
import feign.RequestInterceptor;
import feign.RequestTemplate;

public class UserIdFeignRequestInterceptor implements RequestInterceptor {

    private final String internalToken;

    public UserIdFeignRequestInterceptor(String internalToken) {
        this.internalToken = internalToken;
    }

    @Override
    public void apply(RequestTemplate template) {
        Long userId = UserContext.getUserId();
        if (userId != null) {
            template.header(AuthConstant.HEADER_USER_ID, String.valueOf(userId));
        }
        String role = UserContext.getRole();
        if (StrUtil.isNotBlank(role)) {
            template.header(AuthConstant.HEADER_USER_ROLE, role);
        }
        if (StrUtil.isNotBlank(internalToken)) {
            template.header(AuthConstant.HEADER_INTERNAL_TOKEN, internalToken);
        }
    }
}
