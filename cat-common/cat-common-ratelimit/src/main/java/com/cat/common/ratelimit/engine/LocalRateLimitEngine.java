package com.cat.common.ratelimit.engine;

import com.cat.common.ratelimit.enums.RateLimitAlgorithm;
import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.model.RateLimitRule;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;

/**
 * 单机本地内存限流引擎（完整支持令牌桶、滑动窗口、固定窗口三种算法）。
 * <p>
 * 既可用于 {@code cat.ratelimit.mode=local} 或无 Redis 的单机/离线测试环境，也用作 Redis 故障熔断时的本地降级引擎。
 * 内置最大 Key 上限与定期/超限驱逐机制，避免高基数维度导致内存泄漏。
 */
public class LocalRateLimitEngine implements RateLimitEngine {

    private static final int SWEEP_INTERVAL_CALLS = 1024;

    private final int maxKeys;
    private final LongSupplier clockMillis;
    private final ConcurrentHashMap<String, BucketState> states = new ConcurrentHashMap<>();
    private final AtomicInteger opsSinceSweep = new AtomicInteger(0);

    public LocalRateLimitEngine(int maxKeys) {
        this(maxKeys, System::currentTimeMillis);
    }

    public LocalRateLimitEngine(int maxKeys, LongSupplier clockMillis) {
        this.maxKeys = Math.max(100, maxKeys);
        this.clockMillis = clockMillis == null ? System::currentTimeMillis : clockMillis;
    }

    @Override
    public RateLimitDecision tryAcquire(String key, RateLimitRule rule, long requested) {
        long nowMs = clockMillis.getAsLong();
        maybeEvict(nowMs);

        BucketState state = states.compute(key, (k, existing) -> {
            if (existing == null || existing.algorithm != rule.algorithm() || existing.isExpired(nowMs)) {
                return BucketState.create(rule.algorithm(), rule, nowMs);
            }
            return existing;
        });

        synchronized (state) {
            return switch (rule.algorithm()) {
                case TOKEN_BUCKET -> acquireTokenBucket(state, rule, requested, nowMs);
                case SLIDING_WINDOW -> acquireSlidingWindow(state, rule, requested, nowMs);
                case FIXED_WINDOW -> acquireFixedWindow(state, rule, requested, nowMs);
            };
        }
    }

    /**
     * 当前内存缓存的活跃桶数量（主要用于测试与监控诊断）
     */
    public int activeKeyCount() {
        return states.size();
    }

    /**
     * 清空本地限流状态（主要用于测试隔离）
     */
    public void clear() {
        states.clear();
    }

    private RateLimitDecision acquireTokenBucket(BucketState state, RateLimitRule rule, long requested, long nowMs) {
        long capacity = rule.effectiveLimit();
        double ratePerMs = (double) rule.permits() / (double) rule.windowMillis();
        long ttlMs = Math.max(2000L, (long) Math.ceil((capacity / ratePerMs) * 2.0d));

        long delta = nowMs - state.lastTsMs;
        if (delta > 0L) {
            state.tokens = Math.min(capacity, state.tokens + delta * ratePerMs);
            state.lastTsMs = nowMs;
        }
        state.expireAtMs = nowMs + ttlMs;

        if (state.tokens >= requested) {
            state.tokens -= requested;
            long remaining = (long) Math.floor(state.tokens);
            long msToFull = (long) Math.ceil((capacity - state.tokens) / ratePerMs);
            long resetEpochSeconds = (nowMs + Math.max(0L, msToFull) + 999L) / 1000L;
            return RateLimitDecision.allowed(capacity, remaining, resetEpochSeconds, false);
        }

        double deficit = requested - state.tokens;
        long retryAfterMs = Math.max(1L, (long) Math.ceil(deficit / ratePerMs));
        long resetEpochSeconds = (nowMs + retryAfterMs + 999L) / 1000L;
        return RateLimitDecision.rejected(capacity, (long) Math.floor(state.tokens), retryAfterMs, resetEpochSeconds, false);
    }

    private RateLimitDecision acquireSlidingWindow(BucketState state, RateLimitRule rule, long requested, long nowMs) {
        long permits = rule.permits();
        long windowMs = rule.windowMillis();
        long windowStart = nowMs - windowMs;
        ArrayDeque<Long> deque = state.timestamps;

        while (!deque.isEmpty() && deque.peekFirst() <= windowStart) {
            deque.pollFirst();
        }
        state.expireAtMs = nowMs + windowMs + 1000L;

        if (deque.size() + requested <= permits) {
            for (long i = 0; i < requested; i++) {
                deque.addLast(nowMs);
            }
            long remaining = Math.max(0L, permits - deque.size());
            long oldest = deque.isEmpty() ? nowMs : deque.peekFirst();
            long resetEpochSeconds = (oldest + windowMs + 999L) / 1000L;
            return RateLimitDecision.allowed(permits, remaining, resetEpochSeconds, false);
        }

        long oldest = deque.isEmpty() ? nowMs : deque.peekFirst();
        long retryAfterMs = Math.max(1L, oldest + windowMs - nowMs);
        long remaining = Math.max(0L, permits - deque.size());
        long resetEpochSeconds = (nowMs + retryAfterMs + 999L) / 1000L;
        return RateLimitDecision.rejected(permits, remaining, retryAfterMs, resetEpochSeconds, false);
    }

    private RateLimitDecision acquireFixedWindow(BucketState state, RateLimitRule rule, long requested, long nowMs) {
        long permits = rule.permits();
        long windowMs = rule.windowMillis();

        if (nowMs - state.windowStartMs >= windowMs) {
            state.windowStartMs = nowMs;
            state.count = 0L;
        }
        long windowEndMs = state.windowStartMs + windowMs;
        state.expireAtMs = windowEndMs;
        long resetEpochSeconds = (windowEndMs + 999L) / 1000L;

        if (state.count + requested <= permits) {
            state.count += requested;
            long remaining = Math.max(0L, permits - state.count);
            return RateLimitDecision.allowed(permits, remaining, resetEpochSeconds, false);
        }

        long retryAfterMs = Math.max(1L, windowEndMs - nowMs);
        long remaining = Math.max(0L, permits - state.count);
        return RateLimitDecision.rejected(permits, remaining, retryAfterMs, resetEpochSeconds, false);
    }

    private void maybeEvict(long nowMs) {
        int currentSize = states.size();
        boolean periodicSweep = (opsSinceSweep.incrementAndGet() & (SWEEP_INTERVAL_CALLS - 1)) == 0;
        if (currentSize < maxKeys && !periodicSweep) {
            return;
        }
        Iterator<Map.Entry<String, BucketState>> it = states.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, BucketState> entry = it.next();
            if (entry.getValue().isExpired(nowMs)) {
                it.remove();
            }
        }
        if (states.size() >= maxKeys) {
            // 极端高基数洪峰下强制腾出约 10% 空间，保障 JVM 内存有界
            int targetEvict = Math.max(1, maxKeys / 10);
            int evicted = 0;
            Iterator<Map.Entry<String, BucketState>> overflowIt = states.entrySet().iterator();
            while (overflowIt.hasNext() && evicted < targetEvict) {
                overflowIt.next();
                overflowIt.remove();
                evicted++;
            }
        }
    }

    private static final class BucketState {
        final RateLimitAlgorithm algorithm;
        double tokens;
        long lastTsMs;
        ArrayDeque<Long> timestamps;
        long windowStartMs;
        long count;
        volatile long expireAtMs;

        private BucketState(RateLimitAlgorithm algorithm) {
            this.algorithm = algorithm;
        }

        static BucketState create(RateLimitAlgorithm algorithm, RateLimitRule rule, long nowMs) {
            BucketState state = new BucketState(algorithm);
            switch (algorithm) {
                case TOKEN_BUCKET -> {
                    state.tokens = rule.effectiveLimit();
                    state.lastTsMs = nowMs;
                    state.expireAtMs = nowMs + Math.max(2000L, rule.windowMillis() * 2L);
                }
                case SLIDING_WINDOW -> {
                    state.timestamps = new ArrayDeque<>();
                    state.expireAtMs = nowMs + rule.windowMillis() + 1000L;
                }
                case FIXED_WINDOW -> {
                    state.windowStartMs = nowMs;
                    state.count = 0L;
                    state.expireAtMs = nowMs + rule.windowMillis();
                }
            }
            return state;
        }

        boolean isExpired(long nowMs) {
            return nowMs > expireAtMs;
        }
    }

}
