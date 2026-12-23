package com.cat.simple.process.controller;

import com.cat.common.model.response.HttpResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.simple.process.exception.ProcessValidationException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 流程定义控制器专属异常处理器：将 {@link ProcessValidationException} 转为 HTTP 400 + 结构化 {@code data.errors}/{@code data.warnings}
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = ProcessDefinitionController.class)
public class ProcessExceptionHandler {

    @ExceptionHandler(ProcessValidationException.class)
    public HttpResult<Map<String, Object>> handleProcessValidation(ProcessValidationException e,
                                                                   HttpServletRequest request,
                                                                   HttpServletResponse response) {
        log.warn("[{} {}] 流程定义发布校验未通过({} 处错误, {} 处警告): {}",
                request.getMethod(), request.getRequestURI(), e.getErrors().size(), e.getWarnings().size(), e.getMessage());
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        Map<String, Object> payload = new LinkedHashMap<>(2);
        payload.put("errors", e.getErrors());
        payload.put("warnings", e.getWarnings());
        return HttpResult.back(HttpResultStatus.BAD_REQUEST.code(), payload, e.getMessage());
    }

}
