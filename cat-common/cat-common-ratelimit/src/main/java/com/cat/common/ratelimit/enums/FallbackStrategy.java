package com.cat.common.ratelimit.enums;

/**
 * 分布式限流引擎（Redis）故障或熔断时的降级策略
 */
public enum FallbackStrategy {

    /**
     * 跟随全局配置 {@code cat.ratelimit.default-fallback}
     */
    DEFAULT,

    /**
     * 降级到本地内存限流引擎（推荐默认值：既不拖垮业务，也不彻底裸奔）
     */
    LOCAL,

    /**
     * 直接放行（Fail-Open，适合非敏感只读接口）
     */
    ALLOW,

    /**
     * 直接拒绝（Fail-Close，适合高敏发信、支付、防爆破接口）
     */
    DENY

}
