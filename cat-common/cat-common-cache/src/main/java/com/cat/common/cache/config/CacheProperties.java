package com.cat.common.cache.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 缓存防击穿、空值短缓存、降级限流与熔断配置
 */
@Data
@ConfigurationProperties(prefix = "cat.cache")
public class CacheProperties {

    /**
     * 分布式锁最大等待时间（秒）
     */
    private long lockWaitSeconds = 3L;

    /**
     * 分布式锁固定租约时间（秒，不使用无限看门狗，防止慢查询卡死导致锁永不释放）
     */
    private long lockLeaseSeconds = 30L;

    /**
     * 本机 Single-Flight 等待线程最大等待时间（秒）
     */
    private long singleFlightWaitSeconds = 5L;

    /**
     * 空值缓存默认过期时间（秒）
     */
    private long nullTtlSeconds = 60L;

    /**
     * 触发随机抖动的最小 TTL 阈值（秒，小于该值不抖动）
     */
    private long jitterMinTtlSeconds = 60L;

    /**
     * 降级回源本地全局并发许可数（Semaphore 许可）
     */
    private int fallbackPermits = 4;

    /**
     * 获取降级回源许可的最大等待时间（毫秒）
     */
    private long fallbackAcquireTimeoutMs = 300L;

    /**
     * Redis 连续失败触发熔断的次数阈值
     */
    private int circuitBreakerFailureThreshold = 5;

    /**
     * 熔断打开持续时间（秒）
     */
    private long circuitBreakerOpenSeconds = 15L;

    /**
     * 降级告警日志限频周期（秒）
     */
    private long degradeLogIntervalSeconds = 10L;

}
