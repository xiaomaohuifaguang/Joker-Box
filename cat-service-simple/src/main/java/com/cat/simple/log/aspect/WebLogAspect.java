package com.cat.simple.log.aspect;

import com.cat.common.security.util.SecurityUtils;
import com.cat.common.web.filter.TraceIdFilter;
import com.cat.common.web.util.ServletUtils;
import com.cat.simple.config.ThreadPoolConfig;
import com.cat.simple.log.config.WebLogProperties;
import com.cat.simple.log.model.entity.WebLogDO;
import com.cat.simple.log.service.WebLogService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;

import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Web 请求审计日志切面：
 * <ul>
 *   <li>异步落库（不阻塞主请求响应）</li>
 *   <li>自动脱敏敏感字段（password / token / secret / authorization 等）与敏感响应体</li>
 *   <li>记录真实客户端 IP（经 {@link ServletUtils#getClientIp}）、操作人 ID 与链路追踪 {@code traceId}</li>
 * </ul>
 */
@Slf4j
@Aspect
@Order(1)
@Component
public class WebLogAspect {

    private static final String REDACTED = "******";

    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "password",
            "oldpassword",
            "newpassword",
            "token",
            "refreshtoken",
            "secret",
            "authorization",
            "apikey",
            "secretkey"
    );

    private static final Set<String> SENSITIVE_RESPONSE_PATHS = Set.of(
            "/auth/getToken"
    );

    private final WebLogService webLogService;
    private final WebLogProperties webLogProperties;
    private final ObjectMapper objectMapper;
    private final Executor webLogTaskExecutor;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public WebLogAspect(WebLogService webLogService,
                        WebLogProperties webLogProperties,
                        ObjectMapper objectMapper,
                        @Qualifier(ThreadPoolConfig.WEB_LOG_EXECUTOR) Executor webLogTaskExecutor) {
        this.webLogService = webLogService;
        this.webLogProperties = webLogProperties;
        this.objectMapper = objectMapper;
        this.webLogTaskExecutor = webLogTaskExecutor;
    }

    @Pointcut("execution(public * com.cat.simple..controller.*.*(..))")
    public void webLogPointcut() {
    }

    @Around("webLogPointcut()")
    public Object doAround(ProceedingJoinPoint point) throws Throwable {
        if (!webLogProperties.isEnabled()) {
            return point.proceed();
        }
        HttpServletRequest request = ServletUtils.getRequest();
        if (request == null) {
            return point.proceed();
        }
        String reqPath = request.getServletPath();
        if (isExcluded(reqPath)) {
            return point.proceed();
        }

        long startMillis = System.currentTimeMillis();
        WebLogDO webLog = buildWebLog(point, request, reqPath);

        try {
            Object result = point.proceed();
            if (SENSITIVE_RESPONSE_PATHS.contains(reqPath)) {
                webLog.setRepArgs(REDACTED);
            } else {
                webLog.setRepArgs(truncate(toRedactedJson(result)));
            }
            return result;
        } catch (Throwable e) {
            webLog.setRepArgs(truncate(e.getClass().getSimpleName() + ": " + e.getMessage()));
            throw e;
        } finally {
            long endMillis = System.currentTimeMillis();
            webLog.setResTime(endMillis - startMillis);
            webLog.setEndTime(LocalDateTime.now());
            // 若控制器执行期间刚建立或刷新了用户上下文，补充捕获 userId
            if (webLog.getUserId() == null) {
                Integer userId = SecurityUtils.getUserIdOrNull();
                if (userId != null) {
                    webLog.setUserId(String.valueOf(userId));
                }
            }
            persistAsync(webLog);
        }
    }

    private WebLogDO buildWebLog(ProceedingJoinPoint point, HttpServletRequest request, String reqPath) {
        WebLogDO webLog = new WebLogDO();
        webLog.setReqPath(reqPath);
        webLog.setReqMethod(request.getMethod());
        webLog.setReqArgs(truncate(serializeArgs(point.getArgs())));
        webLog.setClassName(point.getSignature().getDeclaringTypeName());
        webLog.setMethodName(point.getSignature().getName());
        webLog.setRemoteAddr(ServletUtils.getClientIp(request));
        webLog.setCreateTime(LocalDateTime.now());

        Integer userId = SecurityUtils.getUserIdOrNull();
        if (userId != null) {
            webLog.setUserId(String.valueOf(userId));
        }
        String traceId = MDC.get(TraceIdFilter.MDC_KEY);
        if (StringUtils.hasText(traceId)) {
            webLog.setTraceId(traceId);
        }
        return webLog;
    }

    private void persistAsync(WebLogDO webLog) {
        try {
            webLogTaskExecutor.execute(() -> {
                try {
                    webLogService.save(webLog);
                } catch (Exception e) {
                    log.error("WebLog 异步落库失败 [path={}]", webLog.getReqPath(), e);
                }
            });
        } catch (Exception e) {
            log.warn("WebLog 提交异步线程池失败 [path={}]: {}", webLog.getReqPath(), e.getMessage());
        }
    }

    private boolean isExcluded(String reqPath) {
        if (!StringUtils.hasText(reqPath) || CollectionUtils.isEmpty(webLogProperties.getExcludePaths())) {
            return false;
        }
        for (String pattern : webLogProperties.getExcludePaths()) {
            if (StringUtils.hasText(pattern) && pathMatcher.match(pattern, reqPath)) {
                return true;
            }
        }
        return false;
    }

    private String serializeArgs(Object[] args) {
        if (args == null || args.length == 0) {
            return "{}";
        }
        Map<String, Object> argsMap = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            String key = (arg == null ? "arg" : arg.getClass().getSimpleName()) + "#" + i;
            argsMap.put(key, resolveArgValue(arg));
        }
        return toRedactedJson(argsMap);
    }

    private Object resolveArgValue(Object arg) {
        if (arg == null) {
            return null;
        }
        if (arg instanceof MultipartFile file) {
            Map<String, Object> fileSummary = new LinkedHashMap<>();
            fileSummary.put("name", file.getOriginalFilename() == null ? "" : file.getOriginalFilename());
            fileSummary.put("size", file.getSize());
            return fileSummary;
        }
        if (arg instanceof MultipartFile[] files) {
            return Arrays.stream(files).map(this::resolveArgValue).toList();
        }
        if (arg instanceof HttpServletRequest
                || arg instanceof HttpServletResponse
                || arg instanceof InputStream
                || arg instanceof OutputStream
                || arg instanceof BindingResult) {
            return arg.getClass().getSimpleName() + " [ignored]";
        }
        if (arg instanceof String str && str.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return REDACTED;
        }
        return arg;
    }

    private String toRedactedJson(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof ResponseBodyEmitter) {
            return value.getClass().getSimpleName() + " [streaming]";
        }
        try {
            JsonNode tree = objectMapper.valueToTree(value);
            redactNode(tree);
            return objectMapper.writeValueAsString(tree);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private void redactNode(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node instanceof ObjectNode objectNode) {
            for (Map.Entry<String, JsonNode> entry : objectNode.properties()) {
                if (isSensitiveKey(entry.getKey())) {
                    entry.setValue(TextNode.valueOf(REDACTED));
                } else {
                    redactNode(entry.getValue());
                }
            }
        } else if (node instanceof ArrayNode arrayNode) {
            for (JsonNode item : arrayNode) {
                redactNode(item);
            }
        }
    }

    private boolean isSensitiveKey(String fieldName) {
        if (!StringUtils.hasText(fieldName)) {
            return false;
        }
        String normalized = fieldName.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        return SENSITIVE_KEYS.contains(normalized);
    }

    private String truncate(String text) {
        if (text == null) {
            return null;
        }
        int maxLen = Math.max(100, webLogProperties.getMaxLength());
        return text.length() > maxLen
                ? text.substring(0, maxLen) + "... [truncated, total=" + text.length() + "]"
                : text;
    }

}
