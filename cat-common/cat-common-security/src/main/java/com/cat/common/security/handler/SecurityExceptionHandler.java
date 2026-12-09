package com.cat.common.security.handler;

import com.cat.common.model.response.HttpResult;
import com.cat.common.model.response.HttpResultStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Controller 层安全异常处理器（优先于 GlobalExceptionHandler，防止 401/403 被兜底为 500）
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(SecurityExceptionHandler.class);

    @ExceptionHandler(AuthenticationException.class)
    public HttpResult<?> handleAuthentication(AuthenticationException e,
                                              HttpServletRequest request,
                                              HttpServletResponse response) {
        log.warn("[{} {}] 鉴权失败: {}", request.getMethod(), request.getRequestURI(), e.getMessage());
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        return HttpResult.back(HttpResultStatus.UNAUTHORIZED);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public HttpResult<?> handleAccessDenied(AccessDeniedException e,
                                            HttpServletRequest request,
                                            HttpServletResponse response) {
        log.warn("[{} {}] 权限不足: {}", request.getMethod(), request.getRequestURI(), e.getMessage());
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return HttpResult.back(HttpResultStatus.FORBIDDEN);
    }

}
