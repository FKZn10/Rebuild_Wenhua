package com.fundguard.common.auth;

import com.fundguard.domain.vo.AuthUserVO;

public final class AuthContext {
    private static final ThreadLocal<AuthUserVO> USER = new ThreadLocal<>();

    private AuthContext() {}

    public static AuthUserVO current() {
        return USER.get();
    }

    /** 仅显式关闭强制登录且请求未带令牌时使用兼容演示身份。 */
    public static boolean anonymousDemo() {
        return current() != null && current().token() == null;
    }

    static void set(AuthUserVO user) {
        USER.set(user);
    }

    static void clear() {
        USER.remove();
    }
}
