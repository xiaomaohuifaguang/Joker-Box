package com.cat.common.ratelimit.support;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * 轻量级无锁 Redis 熔断器（CLOSED -> OPEN -> HALF_OPEN 单探针试探），
 * 防止 Redis 故障时每个请求都阻塞等待超时拖垮业务线程。
 */
public class RateLimitCircuitBreaker {

    private final int failureThreshold;
    private final long openDurationMillis;
    private final LongSupplier clockMillis;

    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicLong openUntilMillis = new AtomicLong(0L);
    private final AtomicBoolean halfOpenProbeInFlight = new AtomicBoolean(false);

    public RateLimitCircuitBreaker(int failureThreshold, long openDurationMillis) {
        this(failureThreshold, openDurationMillis, System::currentTimeMillis);
    }

    public RateLimitCircuitBreaker(int failureThreshold, long openDurationMillis, LongSupplier clockMillis) {
        this.failureThreshold = Math.max(1, failureThreshold);
        this.openDurationMillis = Math.max(1000L, openDurationMillis);
        this.clockMillis = clockMillis == null ? System::currentTimeMillis : clockMillis;
    }

    /**
     * 判断当前请求是否允许访问 Redis（CLOSED 放行，OPEN 拒绝，HALF_OPEN 仅放行 1 个探针）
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
     * 半开探针遇到非 Redis 预期外异常时释放探针位，避免半开状态卡死
     */
    public void releaseProbe() {
        halfOpenProbeInFlight.set(false);
    }

}
