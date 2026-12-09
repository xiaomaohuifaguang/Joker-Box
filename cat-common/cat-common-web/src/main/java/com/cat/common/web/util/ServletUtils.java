package com.cat.common.web.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Servlet 请求/响应上下文工具类
 */
public final class ServletUtils {

    private static final String UNKNOWN = "unknown";

    private ServletUtils() {
    }

    /**
     * 获取当前线程绑定的 HttpServletRequest（非 Web 请求线程返回 null）
     */
    public static HttpServletRequest getRequest() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs == null ? null : attrs.getRequest();
    }

    /**
     * 获取当前线程绑定的 HttpServletResponse（非 Web 请求线程返回 null）
     */
    public static HttpServletResponse getResponse() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs == null ? null : attrs.getResponse();
    }

    /**
     * 获取当前请求客户端真实 IP（依次优先解析 X-Forwarded-For 首段、X-Real-IP、remoteAddr）
     */
    public static String getClientIp() {
        return getClientIp(getRequest());
    }

    /**
     * 从指定请求中解析客户端真实 IP（request 为 null 时返回空串）
     */
    public static String getClientIp(HttpServletRequest request) {
        if (request == null) {
            return "";
        }
        String ip = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(ip) && !UNKNOWN.equalsIgnoreCase(ip)) {
            int commaIdx = ip.indexOf(',');
            return commaIdx > 0 ? ip.substring(0, commaIdx).trim() : ip.trim();
        }
        ip = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(ip) && !UNKNOWN.equalsIgnoreCase(ip)) {
            return ip.trim();
        }
        return request.getRemoteAddr();
    }

    /**
     * 直接向响应输出 JSON（常用于过滤器、鉴权拦截器等场景）
     */
    public static void writeJson(HttpServletResponse response, Object body, ObjectMapper objectMapper) throws IOException {
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }

}
