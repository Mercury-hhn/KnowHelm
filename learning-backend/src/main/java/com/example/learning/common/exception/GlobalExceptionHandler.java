package com.example.learning.common.exception;

import com.example.learning.common.model.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * 全局异常处理：统一将异常转换为 {code,msg} 响应，并记录控制台及 INFO 日志。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 业务异常：记录 INFO 日志并返回自定义错误码。
     * P0-09: 对 401 未认证异常返回标准 HTTP 401，确保前端拦截器与代理层正确识别会话失效。
     */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> handleBiz(BizException e) {
        log.info("[BizException] code={} message={}", e.getCode(), e.getMessage());
        HttpStatus status = e.getCode() == 401 ? HttpStatus.UNAUTHORIZED : HttpStatus.OK;
        return ResponseEntity.status(status).body(ApiResponse.error(e.getCode(), e.getMessage()));
    }

    /**
     * Spring Validation 参数校验异常。
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ApiResponse<Void> handleValidation(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
            .findFirst()
            .map(err -> err.getField() + ":" + err.getDefaultMessage())
            .orElse("参数不合法");
        log.info("[Validation] {}", msg);
        return ApiResponse.error(400, msg);
    }

    /**
     * 约束校验异常。
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ApiResponse<Void> handleConstraint(ConstraintViolationException e) {
        log.info("[ConstraintViolation] {}", e.getMessage());
        return ApiResponse.error(400, e.getMessage());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ApiResponse<Void> handleMissingRequestParameter(MissingServletRequestParameterException e) {
        log.info("[MissingRequestParameter] {}", e.getMessage());
        return ApiResponse.error(400, "缺少请求参数：" + e.getParameterName());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ApiResponse<Void> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        log.info("[TypeMismatch] {}", e.getMessage());
        return ApiResponse.error(400, "参数格式不正确：" + e.getName());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ApiResponse<Void> handleMessageNotReadable(HttpMessageNotReadableException e) {
        log.info("[MessageNotReadable] {}", e.getMessage());
        return ApiResponse.error(400, "请求体格式不正确");
    }

    /**
     * 权限不足统一处理，返回 403。
     */
    @ExceptionHandler({AuthorizationDeniedException.class, AccessDeniedException.class})
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public ApiResponse<Void> handleAccessDenied(Exception e) {
        log.warn("[AccessDenied] {}", e.getMessage());
        return ApiResponse.error(403, "无权访问该资源");
    }

    /**
     * 静态资源不存在：按 404 处理，避免误记为系统异常。
     */
    @ExceptionHandler(NoResourceFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ApiResponse<Void> handleNoResource(NoResourceFoundException e) {
        log.warn("[NoResource] {}", e.getMessage());
        return ApiResponse.error(404, "资源不存在");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    @ResponseStatus(HttpStatus.METHOD_NOT_ALLOWED)
    public ApiResponse<Void> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        log.warn("[MethodNotAllowed] {}", e.getMessage());
        return ApiResponse.error(405, "请求方法不支持");
    }

    /**
     * 兜底异常，记录错误堆栈。
     */
    @ExceptionHandler(Exception.class)
    public ApiResponse<Void> handleOther(Exception e, HttpServletResponse response) {
        if (DatabaseAvailability.isConnectionUnavailable(e)) {
            log.warn("[DatabaseUnavailable] Connection temporarily unavailable");
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return ApiResponse.error(503, "服务暂不可用，请稍后重试");
        }
        log.error("[SystemException] Unexpected error occurred", e);
        return ApiResponse.error(500, "系统繁忙，请稍后再试");
    }
}
