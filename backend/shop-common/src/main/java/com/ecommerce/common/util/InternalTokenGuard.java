package com.ecommerce.common.util;

import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class InternalTokenGuard {

    private InternalTokenGuard() {
    }

    public static void validate(String token, String component) {
        if (StrUtil.isBlank(token)) {
            throw new IllegalStateException(component + " 未配置内部调用令牌："
                    + "请设置环境变量 INTERNAL_TOKEN（或配置项 ecommerce.internal.token）。"
                    + "留空会使业务服务跳过 X-Internal-Token 校验，"
                    + "直连服务端口即可伪造 X-User-Id 冒充任意用户（含管理员）。"
                    + "请检查本地启动环境");
        }
        log.info("{} 内部调用令牌已配置（长度 {}）", component, token.length());
    }
}
