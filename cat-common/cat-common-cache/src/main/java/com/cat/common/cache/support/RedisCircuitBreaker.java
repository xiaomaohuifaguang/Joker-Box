package com.cat.common.cache.support;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * 轻量级无锁 Redis 熔断器（CLOSED -> OPEN -> HALF_OPEN 单探针试探）
 */
public class RedisCircuitBreaker {

    private final int failureThreshold;
    private final long openDurationMillis;
    private final LongSupplier clockMillis;

    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicLong openUntilMillis = new AtomicLong(0L);
    private final AtomicBoolean halfOpenProbeInFlight = new AtomicBoolean(false);

    public RedisCircuitBreaker(int failureThreshold, long openDurationMillis) {
        this(failureThreshold, openDurationMillis, System::currentTimeMillis);
    }

    public RedisCircuitBreaker(int failureThreshold, long openDurationMillis, LongSupplier clockMillis) {
        this.failureThreshold = Math.max(1, failureThreshold);
        this.openDurationMillis = Math.max(1000L, openDurationMillis);
        this.clockMillis = clockMillis;
    }

    /**
     * 判断当前请求是否允许访问 Redis。
     * <ul>
     *   <li>CLOSED：允许</li>
     *   <li>OPEN：直接返回 false，跳过 Redis 走降级</li>
     *   <li>HALF_OPEN：仅放行 1 个探针请求，其余并发继续跳过</li>
     * </ul>
     */
    public boolean allowRequest() {
        long openUntil = openUntilMillis.get();
        if (openUntil == 0L) {
            return true;
        }
        if (clockMillis.getAsLong() < openUntil) {
            return false;
        }
        return halfOpenProbeInFlight.compareAndSet(false, true);
    }

    /**
     * Redis 调用成功：立即重置失败计数并关闭熔断
     */
    public void recordSuccess() {
        consecutiveFailures.set(0);
        openUntilMillis.set(0L);
        halfOpenProbeInFlight.set(false);
    }

    /**
     * Redis 调用失败：达到阈值或半开探针失败时打开熔断
     *
     * @return true 表示本次失败触发了熔断打开（或续开）
     */
    public boolean recordFailure() {
        long now = clockMillis.getAsLong();
        boolean wasOpenOrHalfOpen = openUntilMillis.get() > 0L;
        halfOpenProbeInFlight.set(false);
        if (wasOpenOrHalfOpen) {
            openUntilMillis.set(now + openDurationMillis);
            return true;
        }
        if (consecutiveFailures.incrementAndGet() >= failureThreshold) {
            openUntilMillis.set(now + openDurationMillis);
            return true;
        }
        return false;
    }

    public boolean isOpen() {
        long openUntil = openUntilMillis.get();
        return openUntil > 0L && clockMillis.getAsLong() < openUntil;
    }

    /**
     * 当半开探针发生非 Redis 预期外异常（如反序列化异常）时释放探针标记，避免半开状态卡死
     */
    public void releaseProbe() {
        halfOpenProbeInFlight.set(false);
    }

}
