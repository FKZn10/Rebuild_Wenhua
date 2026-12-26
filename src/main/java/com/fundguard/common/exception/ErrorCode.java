package com.fundguard.common.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** HTTP 状态表达错误类别，业务码区分同一类别下的具体原因。 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    INVALID_ARGUMENT(40001, HttpStatus.BAD_REQUEST, "请求参数无效"),
    UNAUTHORIZED(40101, HttpStatus.UNAUTHORIZED, "账号、密码或登录凭证无效"),
    FORBIDDEN(40301, HttpStatus.FORBIDDEN, "当前角色无权执行此操作"),
    NOT_FOUND(40401, HttpStatus.NOT_FOUND, "记录不存在"),
    DUPLICATE_KEY(40901, HttpStatus.CONFLICT, "业务编号或幂等键重复"),
    DATA_CONSTRAINT(40902, HttpStatus.CONFLICT, "数据违反完整性约束"),
    VERSION_CONFLICT(40903, HttpStatus.CONFLICT, "数据已变更，请刷新后重试"),
    INVALID_STATE(40904, HttpStatus.CONFLICT, "当前状态不允许此操作"),
    FUND_LIMIT_EXCEEDED(40905, HttpStatus.CONFLICT, "变更后合同金额不能低于累计实付与冻结之和"),
    INTERNAL_ERROR(50001, HttpStatus.INTERNAL_SERVER_ERROR, "服务内部异常");

    private final int code;
    private final HttpStatus status;
    private final String message;
}
