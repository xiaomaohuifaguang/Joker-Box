package com.cat.common.ratelimit.engine;

import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.model.RateLimitRule;
import com.cat.common.ratelimit.support.KeySanitizer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * 基于 Redis Lua 原子脚本的分布式限流引擎。
 * <p>
 * 特性：
 * <ul>
 *   <li>自动拼接 {@code ${spring.application.name}:ratelimit:} 命名空间前缀，天然隔离多服务共享 Redis；</li>
 *   <li>全部脚本均为单 Key 操作（兼容 Redis Cluster）并在写入同时强制设置有限 {@code PEXPIRE}，杜绝永不过期 Key；</li>
 *   <li>默认使用 Redis 服务端 {@code TIME} 作为基准时钟，消除多实例机器时钟漂移。</li>
 * </ul>
 */
public class RedisRateLimitEngine implements RateLimitEngine {

    private static final String NAMESPACE = "ratelimit:";

    private final StringRedisTemplate redisTemplate;
    private final String keyPrefix;
    private final LongSupplier clockMillis;
    private final boolean useRedisServerTime;
    private final String instanceId = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    private final AtomicLong memberSeq = new AtomicLong(0L);

    private final DefaultRedisScript<List> tokenBucketScript;
    private final DefaultRedisScript<List> slidingWindowScript;
    private final DefaultRedisScript<List> fixedWindowScript;

    public RedisRateLimitEngine(StringRedisTemplate redisTemplate, String applicationName) {
        this(redisTemplate, applicationName, System::currentTimeMillis, true);
    }

    public RedisRateLimitEngine(StringRedisTemplate redisTemplate,
                                String applicationName,
                                LongSupplier clockMillis,
                                boolean useRedisServerTime) {
        this.redisTemplate = redisTemplate;
        this.keyPrefix = KeySanitizer.normalizePrefix(applicationName) + NAMESPACE;
        this.clockMillis = clockMillis == null ? System::currentTimeMillis : clockMillis;
        this.useRedisServerTime = useRedisServerTime;
        this.tokenBucketScript = loadScript("lua/ratelimit_token_bucket.lua");
        this.slidingWindowScript = loadScript("lua/ratelimit_sliding_window.lua");
        this.fixedWindowScript = loadScript("lua/ratelimit_fixed_window.lua");
    }

    @Override
    public RateLimitDecision tryAcquire(String key, RateLimitRule rule, long requested) {
        String fullKey = buildRedisKey(key);
        long nowMs = clockMillis.getAsLong();
        String scriptNowArg = useRedisServerTime ? "0" : String.valueOf(nowMs);

        List<?> rawResult = switch (rule.algorithm()) {
            case TOKEN_BUCKET -> executeTokenBucket(fullKey, rule, requested, scriptNowArg);
            case SLIDING_WINDOW -> executeSlidingWindow(fullKey, rule, requested, scriptNowArg);
            case FIXED_WINDOW -> executeFixedWindow(fullKey, rule, requested);
        };

        if (rawResult == null || rawResult.size() < 3) {
            throw new IllegalStateException("Redis 限流脚本返回结果异常: " + rawResult);
        }
        long allowedFlag = toLong(rawResult.get(0));
        long remaining = Math.max(0L, toLong(rawResult.get(1)));
        long retryAfterMs = Math.max(0L, toLong(rawResult.get(2)));
        long limit = rule.effectiveLimit();

        if (allowedFlag == 1L) {
            long resetEpochSeconds = (nowMs + rule.windowMillis() + 999L) / 1000L;
            return RateLimitDecision.allowed(limit, remaining, resetEpochSeconds, false);
        }
        long resetEpochSeconds = (nowMs + Math.max(1L, retryAfterMs) + 999L) / 1000L;
        return RateLimitDecision.rejected(limit, remaining, retryAfterMs, resetEpochSeconds, false);
    }

    /**
     * 拼接带服务前缀与 {@code ratelimit:} 命名空间的完整 Redis Key
     */
    public String buildRedisKey(String logicalKey) {
        if (logicalKey.startsWith(keyPrefix)) {
            return logicalKey;
        }
        return keyPrefix + logicalKey;
    }

    private List<?> executeTokenBucket(String fullKey, RateLimitRule rule, long requested, String scriptNowArg) {
        long capacity = rule.effectiveLimit();
        double ratePerMs = (double) rule.permits() / (double) rule.windowMillis();
        long ttlMs = Math.max(2000L, (long) Math.ceil((capacity / ratePerMs) * 2.0d));
        return redisTemplate.execute(
                tokenBucketScript,
                Collections.singletonList(fullKey),
                String.valueOf(capacity),
                String.format(Locale.ROOT, "%.10f", ratePerMs),
                scriptNowArg,
                String.valueOf(requested),
                String.valueOf(ttlMs)
        );
    }

    private List<?> executeSlidingWindow(String fullKey, RateLimitRule rule, long requested, String scriptNowArg) {
        String memberId = instanceId + "-" + memberSeq.incrementAndGet();
        return redisTemplate.execute(
                slidingWindowScript,
                Collections.singletonList(fullKey),
                String.valueOf(rule.permits()),
                String.valueOf(rule.windowMillis()),
                scriptNowArg,
                memberId,
                String.valueOf(requested)
        );
    }

    private List<?> executeFixedWindow(String fullKey, RateLimitRule rule, long requested) {
        return redisTemplate.execute(
                fixedWindowScript,
                Collections.singletonList(fullKey),
                String.valueOf(rule.permits()),
                String.valueOf(rule.windowMillis()),
                String.valueOf(requested)
        );
    }

    private static DefaultRedisScript<List> loadScript(String location) {
        DefaultRedisScript<List> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(location));
        script.setResultType(List.class);
        return script;
    }

    private static long toLong(Object val) {
        if (val instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(String.valueOf(val));
    }

}
