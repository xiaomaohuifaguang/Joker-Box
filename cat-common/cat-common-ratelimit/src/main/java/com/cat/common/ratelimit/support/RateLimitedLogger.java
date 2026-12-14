package com.cat.common.ratelimit.support;

import org.slf4j.Logger;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * 限频告警日志工具：防止高频限流或 Redis 故障期间把磁盘日志打满，同时保留累计与抑制计数。
 */
public class RateLimitedLogger {

    private static final int MAX_CATEGORIES = 2048;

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
        this.clockMillis = clockMillis == null ? System::currentTimeMillis : clockMillis;
    }

    public void warn(String category, String detail) {
        Bucket bucket = resolveBucket(category);
        long total = bucket.totalCount.incrementAndGet();
        long now = clockMillis.getAsLong();
        long last = bucket.lastLogMillis.get();
        if (last == 0L || now - last >= intervalMillis) {
            if (bucket.lastLogMillis.compareAndSet(last, now)) {
                long suppressed = bucket.suppressedCount.getAndSet(0L);
                logger.warn("[RateLimit:{}] {} (累计={}次, 上周期抑制={}次)", category, detail, total, suppressed);
                return;
            }
        }
        bucket.suppressedCount.incrementAndGet();
    }

    public void error(String category, String detail, Throwable cause) {
        Bucket bucket = resolveBucket(category);
        long total = bucket.totalCount.incrementAndGet();
        long now = clockMillis.getAsLong();
        long last = bucket.lastLogMillis.get();
        if (last == 0L || now - last >= intervalMillis) {
            if (bucket.lastLogMillis.compareAndSet(last, now)) {
                long suppressed = bucket.suppressedCount.getAndSet(0L);
                logger.error("[RateLimit:{}] {} (累计={}次, 上周期抑制={}次)", category, detail, total, suppressed, cause);
                return;
            }
        }
        bucket.suppressedCount.incrementAndGet();
    }

    private Bucket resolveBucket(String category) {
        String key = (category == null || category.isBlank()) ? "default" : category;
        Bucket existing = buckets.get(key);
        if (existing != null) {
            return existing;
        }
        // 防止高基数动态 category 导致 buckets 无界增长
        if (buckets.size() >= MAX_CATEGORIES) {
            return buckets.computeIfAbsent("overflow", k -> new Bucket());
        }
        return buckets.computeIfAbsent(key, k -> new Bucket());
    }

    private static final class Bucket {
        final AtomicLong lastLogMillis = new AtomicLong(0L);
        final AtomicLong totalCount = new AtomicLong(0L);
        final AtomicLong suppressedCount = new AtomicLong(0L);
    }

}
