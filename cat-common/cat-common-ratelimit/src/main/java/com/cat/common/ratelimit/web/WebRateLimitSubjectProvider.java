package com.cat.common.ratelimit.web;

import com.cat.common.ratelimit.spi.RateLimitSubjectProvider;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Servlet Web 环境限流主体解析器（仅解析客户端 IP；认证信息由子类或自定义 SPI 补充）。
 * <p>
 * 默认 {@code trustProxyHeaders = false}，直接使用 {@link HttpServletRequest#getRemoteAddr()}，
 * 防止客户端伪造 {@code X-Forwarded-For} / {@code X-Real-IP} 绕过 IP 限流。
 */
public class WebRateLimitSubjectProvider implements RateLimitSubjectProvider {

    private static final String UNKNOWN = "unknown";

    private final boolean trustProxyHeaders;

    public WebRateLimitSubjectProvider(boolean trustProxyHeaders) {
        this.trustProxyHeaders = trustProxyHeaders;
    }

    @Override
    public String getUserId() {
        return null;
    }

    @Override
    public boolean isAdmin() {
        return false;
    }

    @Override
    public String getClientIp() {
        HttpServletRequest request = currentRequest();
        if (request == null) {
            return null;
        }
        return extractClientIp(request, trustProxyHeaders);
    }

    /**
     * 提取客户端 IP（根据 {@code trustProxyHeaders} 决定是否信任反向代理头）
     */
    public static String extractClientIp(HttpServletRequest request, boolean trustProxyHeaders) {
        if (request == null) {
            return "";
        }
        if (trustProxyHeaders) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (StringUtils.hasText(forwarded) && !UNKNOWN.equalsIgnoreCase(forwarded.trim())) {
                int commaIdx = forwarded.indexOf(',');
                return commaIdx > 0 ? forwarded.substring(0, commaIdx).trim() : forwarded.trim();
            }
            String realIp = request.getHeader("X-Real-IP");
            if (StringUtils.hasText(realIp) && !UNKNOWN.equalsIgnoreCase(realIp.trim())) {
                return realIp.trim();
            }
        }
        return request.getRemoteAddr();
    }

    protected HttpServletRequest currentRequest() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes servletAttrs) {
            return servletAttrs.getRequest();
        }
        return null;
    }

}
