package com.ecommerce.common.constant;

import org.springframework.util.AntPathMatcher;

public final class AuthConstant {

    private AuthConstant() {
    }

    public static final String HEADER_AUTHORIZATION = "Authorization";

    public static final String BEARER_PREFIX = "Bearer ";

    public static final String HEADER_USER_ID = "X-User-Id";

    public static final String HEADER_USER_ROLE = "X-User-Role";

    public static final String HEADER_INTERNAL_TOKEN = "X-Internal-Token";

    public static final String ROLE_ADMIN = "ADMIN";

    public static final String ROLE_USER = "USER";

    public static final String[] PUBLIC_ENDPOINTS = {
            "POST /api/auth/login",
            "POST /api/user/register",
            "GET /api/product/page",
            "GET /api/product/ids",
            "GET /api/product/*",
            "GET /api/product/*/fresh",
            "GET /api/category/tree",
            "GET /api/agent/health",
            "GET /doc.html",
            "GET /webjars/**",
            "GET /v3/api-docs/**",
            "GET /swagger-ui/**",
            "GET /swagger-ui.html",
            "GET /favicon.ico"
    };

    public static final String[] OPTIONAL_AUTH_ENDPOINTS = {
            "POST /api/agent/chat"
    };

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    public static boolean isPublic(String method, String path) {
        return matches(PUBLIC_ENDPOINTS, method, path);
    }

    public static boolean isOptionalAuth(String method, String path) {
        return matches(OPTIONAL_AUTH_ENDPOINTS, method, path);
    }

    private static boolean matches(String[] endpoints, String method, String path) {
        if (method == null || path == null) {
            return false;
        }
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        for (String entry : endpoints) {
            int sep = entry.indexOf(' ');
            if (sep <= 0 || sep == entry.length() - 1) {
                continue;
            }
            String entryMethod = entry.substring(0, sep);
            String entryPath = entry.substring(sep + 1);
            if (!"*".equals(entryMethod) && !entryMethod.equalsIgnoreCase(method)) {
                continue;
            }
            if (PATH_MATCHER.match(entryPath, path)) {
                return true;
            }
        }
        return false;
    }

    public static final String INTERNAL_PATH_PREFIX = "/api/internal/";

    public static boolean isInternalPath(String path) {
        return path != null && path.startsWith(INTERNAL_PATH_PREFIX);
    }

    public static boolean hasDotSegment(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        for (String segment : path.split("/")) {
            if (".".equals(segment) || "..".equals(segment)) {
                return true;
            }
        }
        return false;
    }
}
