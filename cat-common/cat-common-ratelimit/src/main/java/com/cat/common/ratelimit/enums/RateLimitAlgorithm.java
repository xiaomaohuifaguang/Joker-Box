package com.cat.common.ratelimit.enums;

/**
 * 限流算法类型
 */
public enum RateLimitAlgorithm {

    /**
     * 令牌桶：按恒定速率补充令牌，允许不超过桶容量的突发流量，适合大多数业务接口
     */
    TOKEN_BUCKET("tb"),

    /**
     * 滑动窗口：精确统计最近一个时间窗口内的请求数，消除固定窗口边界突刺，适合登录/验证码防刷
     */
    SLIDING_WINDOW("sw"),

    /**
     * 固定窗口：单计数器轻量实现，开销最低，适合高 QPS 粗粒度保护
     */
    FIXED_WINDOW("fw");

    private final String keyCode;

    RateLimitAlgorithm(String keyCode) {
        this.keyCode = keyCode;
    }

    /**
     * 拼接至 Redis Key 中的算法短标识，防止同一资源切换算法时数据结构冲突
     */
    public String keyCode() {
        return this.keyCode;
    }

}
