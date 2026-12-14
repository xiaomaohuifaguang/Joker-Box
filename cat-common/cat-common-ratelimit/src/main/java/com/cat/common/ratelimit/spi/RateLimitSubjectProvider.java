package com.cat.common.ratelimit.spi;

/**
 * 限流请求主体解析 SPI，用于解耦 Web Servlet 与 Security 上下文。
 * <p>
 * 底座在检测到 Web/Security 类路径时自动装配默认实现，业务服务也可注册自定义 Bean 覆盖（例如按租户、API-Key 或自定义代理头解析）。
 */
public interface RateLimitSubjectProvider {

    /**
     * 获取当前登录用户唯一标识（未登录返回 {@code null}）
     */
    String getUserId();

    /**
     * 当前请求主体是否为管理员（未登录返回 {@code false}）
     */
    boolean isAdmin();

    /**
     * 获取客户端 IP（非 Web 线程或无法识别时返回 {@code null} 或空串）
     */
    String getClientIp();

}
