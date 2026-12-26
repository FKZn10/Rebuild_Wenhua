package com.fundguard.common.exception;

import com.fundguard.common.api.CommonResponse;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** 只返回可公开的提示，避免将 SQL、堆栈或数据库连接信息暴露给调用方。 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public ResponseEntity<CommonResponse<Void>> business(BizException ex) {
        return error(ex.getErrorCode(), ex.getMessage());
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<CommonResponse<Void>> binding(BindException ex) {
        var field = ex.getFieldError();
        if (field == null || field.isBindingFailure()) {
            return error(ErrorCode.INVALID_ARGUMENT);
        }
        return error(ErrorCode.INVALID_ARGUMENT, field.getField() + "：" + field.getDefaultMessage());
    }

    @ExceptionHandler({ConstraintViolationException.class, HandlerMethodValidationException.class,
            MethodArgumentTypeMismatchException.class, ServletRequestBindingException.class,
            HttpMessageNotReadableException.class})
    public ResponseEntity<CommonResponse<Void>> invalidArgument() {
        return error(ErrorCode.INVALID_ARGUMENT);
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<CommonResponse<Void>> duplicateKey() {
        return error(ErrorCode.DUPLICATE_KEY);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<CommonResponse<Void>> constraintViolation() {
        return error(ErrorCode.DATA_CONSTRAINT);
    }

    // MyBatis-Plus 更新命中 0 行时，后续业务层还需主动识别版本冲突。
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<CommonResponse<Void>> optimisticLock() {
        return error(ErrorCode.VERSION_CONFLICT);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<CommonResponse<Void>> unexpected(Exception ex) {
        // 保留 Spring MVC 已识别的 404、405 等 HTTP 状态。
        if (ex instanceof ErrorResponse response) {
            var status = response.getStatusCode();
            return ResponseEntity.status(status).headers(response.getHeaders())
                    .body(CommonResponse.error(status.value(), response.getBody().getTitle()));
        }
        log.error("未处理的服务异常", ex);
        return error(ErrorCode.INTERNAL_ERROR);
    }

    private ResponseEntity<CommonResponse<Void>> error(ErrorCode code) {
        return error(code, code.getMessage());
    }

    private ResponseEntity<CommonResponse<Void>> error(ErrorCode code, String message) {
        return ResponseEntity.status(code.getStatus()).body(CommonResponse.error(code.getCode(), message));
    }
}
