package com.cat.simple.form.controller;

import com.cat.common.model.response.HttpResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.simple.form.exception.FormValidationException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Collections;
import java.util.Map;

/**
 * 动态表单控制器专属异常处理器：将 {@link FormValidationException} 转为 HTTP 400 + 结构化 {@code data.fieldErrors}
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = DynamicFormController.class)
public class FormExceptionHandler {

    @ExceptionHandler(FormValidationException.class)
    public HttpResult<Map<String, Object>> handleFormValidation(FormValidationException e,
                                                                HttpServletRequest request,
                                                                HttpServletResponse response) {
        log.warn("[{} {}] 动态表单字段校验未通过({} 处): {}",
                request.getMethod(), request.getRequestURI(), e.getFieldErrors().size(), e.getMessage());
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        Map<String, Object> payload = Collections.singletonMap("fieldErrors", e.getFieldErrors());
        return HttpResult.back(HttpResultStatus.BAD_REQUEST.code(), payload, e.getMessage());
    }

}
