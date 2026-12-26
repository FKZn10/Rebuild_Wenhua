package com.fundguard.common.api;

/** 统一接口外层结构。成功时 code 为 200，失败时可按业务错误码定位原因。 */
public record CommonResponse<T>(int code, String message, T data, boolean success) {

    public static <T> CommonResponse<T> ok(T data) {
        return new CommonResponse<>(200, "成功", data, true);
    }

    public static CommonResponse<Void> ok() {
        return ok(null);
    }

    public static CommonResponse<Void> error(int code, String message) {
        return new CommonResponse<>(code, message, null, false);
    }
}
