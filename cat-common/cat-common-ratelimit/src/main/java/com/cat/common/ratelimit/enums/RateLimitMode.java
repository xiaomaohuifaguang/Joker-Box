package com.cat.common.ratelimit.enums;

/**
 * 限流运行模式
 */
public enum RateLimitMode {

    /**
     * 分布式模式：优先使用 Redis Lua 原子引擎，无 Redis 或故障时按降级策略处理
     */
    REDIS,

    /**
     * 单机本地模式：始终使用本机内存引擎，不访问 Redis
     */
    LOCAL

}
