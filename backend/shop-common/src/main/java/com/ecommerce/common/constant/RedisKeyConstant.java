package com.ecommerce.common.constant;

public final class RedisKeyConstant {

    private RedisKeyConstant() {
    }

    public static final String TOKEN_PREFIX = "ecommerce:token:";

    public static final long TOKEN_EXPIRE_SECONDS = 24 * 60 * 60L;

    public static final String PRODUCT_DETAIL_PREFIX = "ecommerce:product:detail:";

    public static final long PRODUCT_DETAIL_EXPIRE_SECONDS = 30 * 60L;

    public static final long EMPTY_CACHE_EXPIRE_SECONDS = 5 * 60L;
}
