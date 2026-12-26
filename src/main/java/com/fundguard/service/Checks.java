package com.fundguard.service;

import com.fundguard.common.auth.AuthContext;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import org.springframework.util.StringUtils;

public final class Checks {
    private Checks() {}

    public static <T> T requireFound(T value, String name) {
        if (value == null) {
            throw new BizException(ErrorCode.NOT_FOUND, name + "不存在");
        }
        return value;
    }

    public static void requireUpdated(int count) {
        if (count != 1) {
            throw new BizException(ErrorCode.VERSION_CONFLICT);
        }
    }

    public static void requireDirectReview(Long instanceId) {
        if (instanceId != null) {
            throw new BizException(ErrorCode.INVALID_STATE, "该单据已关联会签，请通过待办中心办理");
        }
    }

    public static String operator(String name) {
        var user = AuthContext.current();
        // 已登录的操作以验签身份留痕，兼容模式保留原来的手填经办人。
        if (user != null && user.token() != null) return user.displayName();
        return StringUtils.hasText(name) ? name.strip() : "系统";
    }
}
