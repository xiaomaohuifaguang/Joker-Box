package com.cat.common.rpc.support;

import com.cat.common.rpc.config.RpcProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.util.ClassUtils;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * 跨服务请求头与链路追踪透传器（供 OpenFeign 与负载均衡 {@code RestClient} 共同复用）。
 * <p>
 * <ul>
 *   <li>优先从 SLF4J MDC 读取 {@code traceId}，无则回退当前 Servlet 请求头或自动生成 32 位 UUID；</li>
 *   <li>仅透传 {@code cat.rpc.propagate-headers} 白名单内的请求头，强制拦截 {@code Host}/{@code Content-Length} 等 hop-by-hop 头；</li>
 *   <li>若调用方已在出站请求上显式设置某请求头，则尊重调用方设置，不做覆盖；</li>
 *   <li>在定时任务、MQ 消费线程、异步线程池或非 Servlet 环境下安全工作，不抛异常。</li>
 * </ul>
 */
public class RpcHeaderPropagator {

    private static final boolean SERVLET_API_PRESENT = ClassUtils.isPresent(
            "jakarta.servlet.http.HttpServletRequest", RpcHeaderPropagator.class.getClassLoader());

    private static final Set<String> FORBIDDEN_HEADERS = Set.of(
            "host", "content-length", "transfer-encoding", "connection", "keep-alive", "upgrade"
    );

    private final RpcProperties properties;

    public RpcHeaderPropagator(RpcProperties properties) {
        this.properties = properties;
    }

    /**
     * 解析本次出站调用需要补充的请求头并写入目标容器
     *
     * @param hasHeaderPredicate 判断出站请求是否已包含指定请求头（忽略大小写）
     * @param headerSetter       写入出站请求头的回调
     */
    public void propagate(Predicate<String> hasHeaderPredicate, BiConsumer<String, String> headerSetter) {
        Map<String, String> resolved = resolveHeaders();
        for (Map.Entry<String, String> entry : resolved.entrySet()) {
            if (!hasHeaderPredicate.test(entry.getKey())) {
                headerSetter.accept(entry.getKey(), entry.getValue());
            }
        }
    }

    /**
     * 计算当前上下文可透传的请求头集合
     */
    public Map<String, String> resolveHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        HttpServletRequest currentRequest = resolveCurrentServletRequest();

        if (properties.isPropagateTraceId()) {
            String traceHeader = StringUtils.hasText(properties.getTraceIdHeader())
                    ? properties.getTraceIdHeader().trim()
                    : "X-Trace-Id";
            String traceId = resolveTraceId(currentRequest, traceHeader);
            if (StringUtils.hasText(traceId)) {
                headers.put(traceHeader, traceId);
            }
        }

        if (currentRequest != null && !CollectionUtils.isEmpty(properties.getPropagateHeaders())) {
            for (String headerName : properties.getPropagateHeaders()) {
                if (!StringUtils.hasText(headerName)) {
                    continue;
                }
                String trimmed = headerName.trim();
                if (FORBIDDEN_HEADERS.contains(trimmed.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                String value = currentRequest.getHeader(trimmed);
                if (StringUtils.hasText(value)) {
                    headers.putIfAbsent(trimmed, value);
                }
            }
        }

        return headers;
    }

    private String resolveTraceId(HttpServletRequest currentRequest, String traceHeader) {
        String mdcKey = StringUtils.hasText(properties.getTraceIdMdcKey())
                ? properties.getTraceIdMdcKey().trim()
                : "traceId";
        String traceId = MDC.get(mdcKey);
        if (StringUtils.hasText(traceId)) {
            return traceId.trim();
        }
        if (currentRequest != null) {
            String incoming = currentRequest.getHeader(traceHeader);
            if (StringUtils.hasText(incoming)) {
                return incoming.trim();
            }
        }
        return UUID.randomUUID().toString().replace("-", "");
    }

    private HttpServletRequest resolveCurrentServletRequest() {
        if (!SERVLET_API_PRESENT) {
            return null;
        }
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            return servletAttributes.getRequest();
        }
        return null;
    }

}
