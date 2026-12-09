package com.cat.common.cache.support;

import org.slf4j.Logger;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * 限频告警日志工具：防止 Redis 故障或高并发降级时日志刷屏，同时保留累计次数
 */
public class RateLimitedLogger {

    private final Logger logger;
    private final long intervalMillis;
    private final LongSupplier clockMillis;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public RateLimitedLogger(Logger logger, long intervalMillis) {
        this(logger, intervalMillis, System::currentTimeMillis);
    }

    public RateLimitedLogger(Logger logger, long intervalMillis, LongSupplier clockMillis) {
        this.logger = logger;
        this.intervalMillis = Math.max(1000L, intervalMillis);
        this.clockMillis = clockMillis;
    }

    public void warn(String category, String detail) {
        Bucket bucket = buckets.computeIfAbsent(category, k -> new Bucket());
        long total = bucket.totalCount.incrementAndGet();
        long now = clockMillis.getAsLong();
        long last = bucket.lastLogMillis.get();
        if (last == 0L || now - last >= intervalMillis) {
            if (bucket.lastLogMillis.compareAndSet(last, now)) {
                long suppressed = bucket.suppressedCount.getAndSet(0L);
                logger.warn("[Cache:{}] {} (累计={}次, 上周期抑制={}次)", category, detail, total, suppressed);
                return;
            }
        }
        bucket.suppressedCount.incrementAndGet();
    }

    public void error(String category, String detail, Throwable cause) {
        Bucket bucket = buckets.computeIfAbsent(category, k -> new Bucket());
        long total = bucket.totalCount.incrementAndGet();
        long now = clockMillis.getAsLong();
        long last = bucket.lastLogMillis.get();
        if (last == 0L || now - last >= intervalMillis) {
            if (bucket.lastLogMillis.compareAndSet(last, now)) {
                long suppressed = bucket.suppressedCount.getAndSet(0L);
                logger.error("[Cache:{}] {} (累计={}次, 上周期抑制={}次)", category, detail, total, suppressed, cause);
                return;
            }
        }
        bucket.suppressedCount.incrementAndGet();
    }

    private static final class Bucket {
        final AtomicLong lastLogMillis = new AtomicLong(0L);
        final AtomicLong totalCount = new AtomicLong(0L);
        final AtomicLong suppressedCount = new AtomicLong(0L);
    }

}
