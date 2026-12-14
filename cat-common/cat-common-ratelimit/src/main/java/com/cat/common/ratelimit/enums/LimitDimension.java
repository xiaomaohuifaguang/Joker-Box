package com.cat.common.ratelimit.enums;

/**
 * 限流维度枚举。
 * <p>
 * 同一接口叠加多条规则时，按 {@link #order()} 升序（细粒度优先）依次校验，任一不通过即快速拒绝，
 * 避免无效消耗更粗粒度规则的配额。
 */
public enum LimitDimension {

    /**
     * SpEL 表达式维度（如 {@code #req.email}、{@code #username}），用于精准业务字段防刷
     */
    SPEL(10),

    /**
     * 自定义解析器维度，通过 {@code key} 指定 {@code RateLimitKeyResolver} Bean 名称
     */
    CUSTOM(20),

    /**
     * 当前登录用户维度（未登录时回退为 {@code anonymous}）
     */
    USER(30),

    /**
     * 已登录按用户 ID、未登录按客户端 IP（最适合混合接口与全站默认兜底）
     */
    USER_OR_IP(40),

    /**
     * 客户端 IP 维度
     */
    IP(50),

    /**
     * 接口/资源全局维度（所有请求共享同一配额）
     */
    GLOBAL(60);

    private final int order;

    LimitDimension(int order) {
        this.order = order;
    }

    public int order() {
        return this.order;
    }

}
