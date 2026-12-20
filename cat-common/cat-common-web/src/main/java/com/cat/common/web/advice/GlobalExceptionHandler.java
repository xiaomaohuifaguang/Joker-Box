package com.cat.common.web.advice;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.exception.RateLimitException;
import com.cat.common.model.response.HttpResult;
import com.cat.common.model.response.HttpResultStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Locale;
import java.util.stream.Collectors;

/**
 * 全局异常处理器：统一将控制器异常转为 {@link HttpResult}，原始堆栈仅落日志不暴露给前端
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * 429：请求触发限流，设置 HTTP 429 状态码并回写标准限流响应头
     */
    @ExceptionHandler(RateLimitException.class)
    public HttpResult<?> handleRateLimit(RateLimitException e, HttpServletRequest request, HttpServletResponse response) {
        log.warn("[{} {}] 触发限流: {}", request.getMethod(), request.getRequestURI(), e.getMessage());
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        if (e.getLimit() > 0L) {
            response.setHeader(RateLimitException.HEADER_LIMIT, String.valueOf(e.getLimit()));
            response.setHeader(RateLimitException.HEADER_REMAINING, String.valueOf(e.getRemaining()));
        }
        if (e.getResetEpochSeconds() > 0L) {
            response.setHeader(RateLimitException.HEADER_RESET, String.valueOf(e.getResetEpochSeconds()));
        }
        if (e.getRetryAfterSeconds() > 0L) {
            response.setHeader(RateLimitException.HEADER_RETRY_AFTER, String.valueOf(e.getRetryAfterSeconds()));
        }
        return HttpResult.back(e.getCode(), null, e.getMessage());
    }

    /**
     * 业务异常（预期内异常，打 warn 不刷 error 堆栈）
     */
    @ExceptionHandler(BaseBusinessException.class)
    public HttpResult<?> handleBusiness(BaseBusinessException e, HttpServletRequest request) {
        log.warn("[{} {}] 业务异常: {}", request.getMethod(), request.getRequestURI(), e.getMessage());
        return HttpResult.back(e.getCode(), null, e.getMessage());
    }

    /**
     * 请求体 / 表单参数校验失败（@Valid / @Validated，含 MethodArgumentNotValidException）
     */
    @ExceptionHandler(BindException.class)
    public HttpResult<?> handleBind(BindException e, HttpServletRequest request, HttpServletResponse response) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(GlobalExceptionHandler::formatFieldError)
                .filter(msg -> !msg.isBlank())
                .distinct()
                .collect(Collectors.joining("；"));
        if (detail.isBlank()) {
            detail = e.getBindingResult().getGlobalErrors().stream()
                    .map(err -> err.getDefaultMessage() == null ? "" : err.getDefaultMessage().trim())
                    .filter(msg -> !msg.isBlank())
                    .distinct()
                    .collect(Collectors.joining("；"));
        }
        String message = detail.isBlank() ? HttpResultStatus.BAD_REQUEST.msg() : detail;
        log.warn("[{} {}] 参数校验失败: {}", request.getMethod(), request.getRequestURI(), message);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return HttpResult.back(HttpResultStatus.BAD_REQUEST.code(), null, message);
    }

    /**
     * 方法参数级校验失败（@Validated 标注在 Controller 上校验 @RequestParam / @PathVariable）
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public HttpResult<?> handleConstraintViolation(ConstraintViolationException e, HttpServletRequest request, HttpServletResponse response) {
        String detail = e.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .filter(msg -> msg != null && !msg.isBlank())
                .map(String::trim)
                .distinct()
                .collect(Collectors.joining("；"));
        String message = detail.isBlank() ? HttpResultStatus.BAD_REQUEST.msg() : detail;
        log.warn("[{} {}] 参数校验失败: {}", request.getMethod(), request.getRequestURI(), message);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return HttpResult.back(HttpResultStatus.BAD_REQUEST.code(), null, message);
    }

    /**
     * 缺少必填请求参数
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public HttpResult<?> handleMissingParam(MissingServletRequestParameterException e, HttpServletRequest request, HttpServletResponse response) {
        log.warn("[{} {}] 缺少参数: {}", request.getMethod(), request.getRequestURI(), e.getParameterName());
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return HttpResult.back(HttpResultStatus.BAD_REQUEST.code(), null, "缺少必填参数: " + e.getParameterName());
    }

    /**
     * 参数类型不匹配
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public HttpResult<?> handleTypeMismatch(MethodArgumentTypeMismatchException e, HttpServletRequest request, HttpServletResponse response) {
        log.warn("[{} {}] 参数类型不匹配: {}", request.getMethod(), request.getRequestURI(), e.getName());
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return HttpResult.back(HttpResultStatus.BAD_REQUEST.code(), null, "参数类型不匹配: " + e.getName());
    }

    /**
     * 请求体不可读（JSON 格式错误等）
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public HttpResult<?> handleNotReadable(HttpMessageNotReadableException e, HttpServletRequest request, HttpServletResponse response) {
        log.warn("[{} {}] 请求体解析失败: {}", request.getMethod(), request.getRequestURI(), e.getMessage());
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return HttpResult.back(HttpResultStatus.BAD_REQUEST.code(), null, "请求体格式错误");
    }

    /**
     * 404：无匹配处理器或静态资源不存在
     */
    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    public HttpResult<?> handleNotFound(Exception e, HttpServletRequest request, HttpServletResponse response) {
        log.warn("[{} {}] 资源不存在", request.getMethod(), request.getRequestURI());
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        return HttpResult.back(HttpResultStatus.NOT_FOUND);
    }

    /**
     * 405：请求方法不支持
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public HttpResult<?> handleMethodNotSupported(HttpRequestMethodNotSupportedException e, HttpServletRequest request, HttpServletResponse response) {
        log.warn("[{} {}] 方法不支持: {}", request.getMethod(), request.getRequestURI(), e.getMethod());
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return HttpResult.back(HttpResultStatus.METHOD_NOT_ALLOWED.code(), null, "请求方法不支持: " + e.getMethod());
    }

    /**
     * 异步/流式响应写入时客户端已断开连接（如 SSE 客户端主动取消或网络中断），仅记录日志不再回写响应体
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public HttpResult<?> handleAsyncNotUsable(AsyncRequestNotUsableException e, HttpServletRequest request) {
        log.warn("[{} {}] 客户端连接已不可用（可能已主动断开）: {}",
                request.getMethod(), request.getRequestURI(), e.getMessage());
        return null;
    }

    /**
     * 异步/流式请求超时：已提交响应或 SSE 流（text/event-stream）直接静默收口，避免向流式响应写 JSON 触发二次异常
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public HttpResult<?> handleAsyncTimeout(AsyncRequestTimeoutException e,
                                            HttpServletRequest request,
                                            HttpServletResponse response) {
        log.warn("[{} {}] 异步请求超时", request.getMethod(), request.getRequestURI());
        String contentType = response.getContentType();
        boolean isSse = contentType != null
                && contentType.toLowerCase(Locale.ROOT).contains(MediaType.TEXT_EVENT_STREAM_VALUE);
        if (response.isCommitted() || isSse) {
            return null;
        }
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        return HttpResult.back(HttpResultStatus.INTERNAL_ERROR.code(), null, "请求响应超时，请稍后重试");
    }

    /**
     * 兜底异常：不向外暴露原始错误消息，避免泄露内部实现细节
     */
    @ExceptionHandler(Exception.class)
    public HttpResult<?> handleException(Exception e, HttpServletRequest request, HttpServletResponse response) {
        log.error("[{} {}] 系统异常", request.getMethod(), request.getRequestURI(), e);
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        return HttpResult.back(HttpResultStatus.INTERNAL_ERROR.code(), null, "系统异常，请联系管理员");
    }

    private static String formatFieldError(FieldError fe) {
        String defaultMessage = fe.getDefaultMessage();
        if (defaultMessage != null && !defaultMessage.isBlank()) {
            return defaultMessage.trim();
        }
        return fe.getField() + " 不合法";
    }

}
