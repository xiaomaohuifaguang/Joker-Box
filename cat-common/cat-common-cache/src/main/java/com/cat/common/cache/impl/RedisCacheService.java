package com.cat.common.cache.impl;

import com.cat.common.cache.CacheService;
import com.cat.common.cache.config.CacheProperties;
import com.cat.common.cache.support.RateLimitedLogger;
import com.cat.common.cache.support.RedisCircuitBreaker;
import com.cat.common.exception.BaseBusinessException;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.support.NullValue;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * 基于 RedisTemplate + Redisson 的缓存实现。
 * <p>
 * 特性：
 * <ul>
 *   <li>自动按服务名拼接命名空间前缀</li>
 *   <li>getOrLoad / getListOrLoad 内置本机 Single-Flight + Redisson 细粒度锁（固定租约）+ 双重检查</li>
 *   <li>等待者从 Redis 读取独立副本（或在 Redis 不可用时内存深拷贝），避免共享引用互相污染</li>
 *   <li>使用 Spring {@link NullValue#INSTANCE} 做空值短缓存，区分 null 与空 List</li>
 *   <li>内置轻量级 Redis 熔断器与本地 Semaphore 降级限流，防止缓存故障拖垮数据库与 Web 线程</li>
 * </ul>
 */
public class RedisCacheService implements CacheService {

    private static final Logger log = LoggerFactory.getLogger(RedisCacheService.class);
    private static final String LOCK_PREFIX = "lock:";

    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;
    private final RedissonClient redissonClient;
    private final String keyPrefix;
    private final CacheProperties properties;
    private final RedisCircuitBreaker circuitBreaker;
    private final RateLimitedLogger rateLimitedLogger;
    private final Semaphore fallbackSemaphore;
    private final ConcurrentHashMap<String, CompletableFuture<LoadOutcome>> inFlight = new ConcurrentHashMap<>();

    public RedisCacheService(RedisTemplate<String, Object> redisTemplate, ObjectMapper objectMapper) {
        this(redisTemplate, objectMapper, null, "", new CacheProperties(), System::currentTimeMillis);
    }

    public RedisCacheService(RedisTemplate<String, Object> redisTemplate,
                             ObjectMapper objectMapper,
                             String keyPrefix) {
        this(redisTemplate, objectMapper, null, keyPrefix, new CacheProperties(), System::currentTimeMillis);
    }

    public RedisCacheService(RedisTemplate<String, Object> redisTemplate,
                             ObjectMapper objectMapper,
                             RedissonClient redissonClient,
                             String keyPrefix,
                             CacheProperties properties) {
        this(redisTemplate, objectMapper, redissonClient, keyPrefix, properties, System::currentTimeMillis);
    }

    public RedisCacheService(RedisTemplate<String, Object> redisTemplate,
                             ObjectMapper objectMapper,
                             RedissonClient redissonClient,
                             String keyPrefix,
                             CacheProperties properties,
                             LongSupplier clockMillis) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.redissonClient = redissonClient;
        this.keyPrefix = normalizePrefix(keyPrefix);
        this.properties = properties == null ? new CacheProperties() : properties;
        this.circuitBreaker = new RedisCircuitBreaker(
                this.properties.getCircuitBreakerFailureThreshold(),
                TimeUnit.SECONDS.toMillis(this.properties.getCircuitBreakerOpenSeconds()),
                clockMillis
        );
        this.rateLimitedLogger = new RateLimitedLogger(
                log,
                TimeUnit.SECONDS.toMillis(this.properties.getDegradeLogIntervalSeconds()),
                clockMillis
        );
        this.fallbackSemaphore = new Semaphore(Math.max(1, this.properties.getFallbackPermits()));
    }

    private static String normalizePrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            return "";
        }
        String trimmed = prefix.trim();
        return trimmed.endsWith(":") ? trimmed : trimmed + ":";
    }

    private String buildKey(String key) {
        if (keyPrefix.isEmpty() || key.startsWith(keyPrefix)) {
            return key;
        }
        return keyPrefix + key;
    }

    /* ========== String / Object ========== */

    @Override
    public void set(String key, Object value) {
        redisTemplate.opsForValue().set(buildKey(key), value);
    }

    @Override
    public void set(String key, Object value, Duration timeout) {
        redisTemplate.opsForValue().set(buildKey(key), value, timeout);
    }

    @Override
    public <T> T get(String key, Class<T> clazz) {
        Object value = redisTemplate.opsForValue().get(buildKey(key));
        if (value == null || value instanceof NullValue) {
            return null;
        }
        return objectMapper.convertValue(value, clazz);
    }

    @Override
    public <T> List<T> getList(String key, Class<T> elementClass) {
        Object value = redisTemplate.opsForValue().get(buildKey(key));
        if (value == null || value instanceof NullValue) {
            return null;
        }
        JavaType listType = objectMapper.getTypeFactory()
                .constructCollectionType(List.class, elementClass);
        return objectMapper.convertValue(value, listType);
    }

    @Override
    public boolean delete(String key) {
        return redisTemplate.delete(buildKey(key));
    }

    @Override
    public boolean hasKey(String key) {
        return redisTemplate.hasKey(buildKey(key));
    }

    @Override
    public boolean expire(String key, Duration timeout) {
        return Boolean.TRUE.equals(redisTemplate.expire(buildKey(key), timeout));
    }

    @Override
    public Long getExpire(String key) {
        return redisTemplate.getExpire(buildKey(key), TimeUnit.SECONDS);
    }

    @Override
    public long increment(String key, long delta) {
        Long val = redisTemplate.opsForValue().increment(buildKey(key), delta);
        return val == null ? 0L : val;
    }

    /* ========== Hash ========== */

    @Override
    public void hSet(String key, String field, Object value) {
        redisTemplate.opsForHash().put(buildKey(key), field, value);
    }

    @Override
    public <T> T hGet(String key, String field, Class<T> clazz) {
        Object value = redisTemplate.opsForHash().get(buildKey(key), field);
        if (value == null || value instanceof NullValue) {
            return null;
        }
        return objectMapper.convertValue(value, clazz);
    }

    @Override
    public Map<String, Object> hGetAll(String key) {
        HashOperations<String, String, Object> ops = redisTemplate.opsForHash();
        return ops.entries(buildKey(key));
    }

    @Override
    public void hDelete(String key, String... fields) {
        redisTemplate.opsForHash().delete(buildKey(key), (Object[]) fields);
    }

    @Override
    public boolean hHasKey(String key, String field) {
        return redisTemplate.opsForHash().hasKey(buildKey(key), field);
    }

    /* ========== ZSet（有序集合） ========== */

    @Override
    public boolean zAdd(String key, Object value, double score) {
        return Boolean.TRUE.equals(redisTemplate.opsForZSet().add(buildKey(key), value, score));
    }

    @Override
    public Double zScore(String key, Object value) {
        return redisTemplate.opsForZSet().score(buildKey(key), value);
    }

    @Override
    public long zRemove(String key, Object... values) {
        if (values == null || values.length == 0) {
            return 0L;
        }
        Long removed = redisTemplate.opsForZSet().remove(buildKey(key), values);
        return removed == null ? 0L : removed;
    }

    @Override
    public long zCard(String key) {
        Long size = redisTemplate.opsForZSet().zCard(buildKey(key));
        return size == null ? 0L : size;
    }

    @Override
    public long zRemoveRangeByScore(String key, double min, double max) {
        Long removed = redisTemplate.opsForZSet().removeRangeByScore(buildKey(key), min, max);
        return removed == null ? 0L : removed;
    }

    @Override
    public long zRemoveRange(String key, long start, long end) {
        Long removed = redisTemplate.opsForZSet().removeRange(buildKey(key), start, end);
        return removed == null ? 0L : removed;
    }

    /* ========== 防击穿 + 空值短缓存 + 随机抖动回源 ========== */

    @Override
    public <T> T getOrLoad(String key, Class<T> clazz, Duration timeout, Supplier<T> loader) {
        JavaType javaType = objectMapper.getTypeFactory().constructType(clazz);
        return executeGetOrLoad(key, javaType, timeout, loader);
    }

    @Override
    public <T> List<T> getListOrLoad(String key, Class<T> elementClass, Duration timeout, Supplier<List<T>> loader) {
        JavaType listType = objectMapper.getTypeFactory().constructCollectionType(List.class, elementClass);
        return executeGetOrLoad(key, listType, timeout, loader);
    }

    private <T> T executeGetOrLoad(String key, JavaType javaType, Duration timeout, Supplier<T> loader) {
        String fullKey = buildKey(key);

        // 1. 熔断检查：打开时直接跳过 Redis 走限流降级
        if (!circuitBreaker.allowRequest()) {
            rateLimitedLogger.warn("CIRCUIT_OPEN", "Redis 熔断打开，跳过缓存走限流回源 key=" + fullKey);
            return fallbackLoad(fullKey, "CIRCUIT_OPEN", loader);
        }

        // 2. 热路径无锁读缓存
        CacheReadResult<T> firstRead = tryReadCache(fullKey, javaType);
        if (firstRead.isHitNull()) {
            return null;
        }
        if (firstRead.isHit()) {
            return firstRead.value();
        }
        if (firstRead.isRedisError()) {
            return fallbackLoad(fullKey, "READ_FAIL", loader);
        }

        // 3. 本机 Single-Flight：同一 JVM 同 key 仅放 1 个 leader 去抢分布式锁并回源
        CompletableFuture<LoadOutcome> newFuture = new CompletableFuture<>();
        CompletableFuture<LoadOutcome> existing = inFlight.putIfAbsent(fullKey, newFuture);
        if (existing == null) {
            try {
                LoadResult<T> loaded = loadWithDistributedLock(fullKey, javaType, timeout, loader);
                newFuture.complete(loaded.outcome());
                return loaded.value();
            } catch (Throwable t) {
                newFuture.completeExceptionally(t);
                throw t;
            } finally {
                inFlight.remove(fullKey, newFuture);
            }
        }

        // 4. 本机等待者：等 leader 完成后从 Redis 取独立副本（防共享引用污染）
        LoadOutcome outcome;
        try {
            outcome = existing.get(properties.getSingleFlightWaitSeconds(), TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            rateLimitedLogger.warn("SINGLE_FLIGHT_TIMEOUT", "本机等待回源超时，进入限流降级 key=" + fullKey);
            return fallbackLoad(fullKey, "SINGLE_FLIGHT_TIMEOUT", loader);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BaseBusinessException("请求已中断");
        } catch (ExecutionException e) {
            throw unwrapExecutionException(e);
        }

        if (outcome.type() == LoadOutcome.Type.CACHED_NULL) {
            return null;
        }
        if (outcome.type() == LoadOutcome.Type.CACHED_VALUE) {
            CacheReadResult<T> waiterRead = tryReadCache(fullKey, javaType);
            if (waiterRead.isHitNull()) {
                return null;
            }
            if (waiterRead.isHit()) {
                return waiterRead.value();
            }
            return fallbackLoad(fullKey, "WAITER_READ_MISS", loader);
        }
        if (outcome.dbOnlyValue() == null) {
            return null;
        }
        return deepCopy(outcome.dbOnlyValue(), javaType);
    }

    private <T> LoadResult<T> loadWithDistributedLock(String fullKey,
                                                      JavaType javaType,
                                                      Duration timeout,
                                                      Supplier<T> loader) {
        if (redissonClient == null) {
            T value = loader.get();
            boolean written = tryWriteCacheAfterLoad(fullKey, value, timeout);
            return buildLoadResult(value, written);
        }

        RLock lock = redissonClient.getLock(LOCK_PREFIX + fullKey);
        boolean locked;
        try {
            locked = lock.tryLock(properties.getLockWaitSeconds(), properties.getLockLeaseSeconds(), TimeUnit.SECONDS);
            circuitBreaker.recordSuccess();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BaseBusinessException("请求已中断");
        } catch (RedisException | DataAccessException e) {
            handleRedisFailure("LOCK_FAIL", fullKey, e);
            T fallbackValue = fallbackLoad(fullKey, "LOCK_FAIL", loader);
            return LoadResult.dbOnly(fallbackValue);
        }

        if (!locked) {
            // 分布式锁等待超时：先再读一次缓存，仍未命中才走限流降级（且不回写缓存）
            CacheReadResult<T> retryRead = tryReadCache(fullKey, javaType);
            if (retryRead.isHitNull()) {
                return LoadResult.cachedNull();
            }
            if (retryRead.isHit()) {
                return LoadResult.cached(retryRead.value());
            }
            rateLimitedLogger.warn("LOCK_TIMEOUT", "分布式锁等待超时，进入限流降级 key=" + fullKey);
            T fallbackValue = fallbackLoad(fullKey, "LOCK_TIMEOUT", loader);
            return LoadResult.dbOnly(fallbackValue);
        }

        try {
            // 双重检查
            CacheReadResult<T> doubleCheck = tryReadCache(fullKey, javaType);
            if (doubleCheck.isHitNull()) {
                return LoadResult.cachedNull();
            }
            if (doubleCheck.isHit()) {
                return LoadResult.cached(doubleCheck.value());
            }
            if (doubleCheck.isRedisError()) {
                T fallbackValue = fallbackLoad(fullKey, "DOUBLE_CHECK_FAIL", loader);
                return LoadResult.dbOnly(fallbackValue);
            }

            // 回源查库（独立于 Redis 异常捕获，业务异常原样上抛）
            T value = loader.get();
            boolean written = tryWriteCacheAfterLoad(fullKey, value, timeout);
            return buildLoadResult(value, written);
        } finally {
            safeUnlock(lock, fullKey);
        }
    }

    private <T> LoadResult<T> buildLoadResult(T value, boolean written) {
        if (value == null) {
            return written ? LoadResult.cachedNull() : LoadResult.dbOnly(null);
        }
        return written ? LoadResult.cached(value) : LoadResult.dbOnly(value);
    }

    private <T> CacheReadResult<T> tryReadCache(String fullKey, JavaType javaType) {
        boolean recorded = false;
        try {
            Object raw = redisTemplate.opsForValue().get(fullKey);
            circuitBreaker.recordSuccess();
            recorded = true;
            if (raw == null) {
                return CacheReadResult.miss();
            }
            if (raw instanceof NullValue) {
                return CacheReadResult.hitNull();
            }
            T converted = objectMapper.convertValue(raw, javaType);
            return CacheReadResult.hit(converted);
        } catch (RedisException | DataAccessException e) {
            handleRedisFailure("READ_FAIL", fullKey, e);
            recorded = true;
            return CacheReadResult.redisError();
        } finally {
            if (!recorded) {
                circuitBreaker.releaseProbe();
            }
        }
    }

    /**
     * 回源成功后写缓存（含空值短缓存与随机抖动）；写失败只记日志不影响已查出的结果返回
     */
    private boolean tryWriteCacheAfterLoad(String fullKey, Object value, Duration timeout) {
        try {
            if (value == null) {
                Duration nullTtl = applyJitter(Duration.ofSeconds(properties.getNullTtlSeconds()));
                redisTemplate.opsForValue().set(fullKey, NullValue.INSTANCE, nullTtl);
            } else if (timeout == null) {
                redisTemplate.opsForValue().set(fullKey, value);
            } else {
                redisTemplate.opsForValue().set(fullKey, value, applyJitter(timeout));
            }
            circuitBreaker.recordSuccess();
            return true;
        } catch (RedisException | DataAccessException e) {
            handleRedisFailure("WRITE_FAIL", fullKey, e);
            return false;
        }
    }

    private void safeUnlock(RLock lock, String fullKey) {
        try {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        } catch (RedisException | DataAccessException | IllegalMonitorStateException e) {
            handleRedisFailure("UNLOCK_FAIL", fullKey, e);
        }
    }

    private void handleRedisFailure(String category, String fullKey, Throwable e) {
        boolean opened = circuitBreaker.recordFailure();
        rateLimitedLogger.error(category, "Redis 操作异常 key=" + fullKey, e);
        if (opened) {
            rateLimitedLogger.warn("CIRCUIT_TRIPPED",
                    "Redis 连续异常触发熔断打开，将跳过缓存 " + properties.getCircuitBreakerOpenSeconds() + "s");
        }
    }

    /**
     * 限流降级回源：通过本地 Semaphore 控制并发打库数量，超时未拿到许可直接快速失败
     */
    private <T> T fallbackLoad(String fullKey, String reason, Supplier<T> loader) {
        boolean acquired = false;
        try {
            acquired = fallbackSemaphore.tryAcquire(properties.getFallbackAcquireTimeoutMs(), TimeUnit.MILLISECONDS);
            if (!acquired) {
                rateLimitedLogger.warn("FALLBACK_REJECTED",
                        "降级回源限流拒绝 reason=" + reason + ", key=" + fullKey);
                throw new BaseBusinessException("系统繁忙，请稍后重试");
            }
            rateLimitedLogger.warn("FALLBACK_EXEC",
                    "执行降级回源 reason=" + reason + ", key=" + fullKey);
            return loader.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BaseBusinessException("请求已中断");
        } finally {
            if (acquired) {
                fallbackSemaphore.release();
            }
        }
    }

    /**
     * 对较长 TTL（>= jitterMinTtlSeconds）附加 0 ~ +10% 正向随机抖动，防止大批量 key 同时过期引发雪崩
     */
    private Duration applyJitter(Duration timeout) {
        if (timeout == null || timeout.getSeconds() < properties.getJitterMinTtlSeconds()) {
            return timeout;
        }
        long maxExtraMillis = Math.max(1L, timeout.toMillis() / 10L);
        long extraMillis = ThreadLocalRandom.current().nextLong(maxExtraMillis + 1L);
        return timeout.plusMillis(extraMillis);
    }

    /**
     * 在 Redis 写失败降级路径下，为等待者生成独立深拷贝，避免与 leader 共享同一引用
     */
    private <T> T deepCopy(Object value, JavaType javaType) {
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(value);
            return objectMapper.readValue(bytes, javaType);
        } catch (IOException e) {
            throw new RuntimeException("缓存结果深拷贝失败", e);
        }
    }

    private static RuntimeException unwrapExecutionException(ExecutionException e) {
        Throwable cause = e.getCause();
        if (cause instanceof RuntimeException re) {
            return re;
        }
        if (cause instanceof Error err) {
            throw err;
        }
        return new RuntimeException(cause);
    }

    /* ========== 内部状态模型 ========== */

    private record CacheReadResult<T>(State state, T value) {
        enum State { HIT, HIT_NULL, MISS, REDIS_ERROR }

        static <T> CacheReadResult<T> hit(T value) {
            return new CacheReadResult<>(State.HIT, value);
        }

        static <T> CacheReadResult<T> hitNull() {
            return new CacheReadResult<>(State.HIT_NULL, null);
        }

        static <T> CacheReadResult<T> miss() {
            return new CacheReadResult<>(State.MISS, null);
        }

        static <T> CacheReadResult<T> redisError() {
            return new CacheReadResult<>(State.REDIS_ERROR, null);
        }

        boolean isHit() {
            return state == State.HIT;
        }

        boolean isHitNull() {
            return state == State.HIT_NULL;
        }

        boolean isRedisError() {
            return state == State.REDIS_ERROR;
        }
    }

    private record LoadOutcome(Type type, Object dbOnlyValue) {
        enum Type { CACHED_VALUE, CACHED_NULL, DB_ONLY }
    }

    private record LoadResult<T>(T value, LoadOutcome outcome) {
        static <T> LoadResult<T> cached(T value) {
            return new LoadResult<>(value, new LoadOutcome(LoadOutcome.Type.CACHED_VALUE, null));
        }

        static <T> LoadResult<T> cachedNull() {
            return new LoadResult<>(null, new LoadOutcome(LoadOutcome.Type.CACHED_NULL, null));
        }

        static <T> LoadResult<T> dbOnly(T value) {
            return new LoadResult<>(value, new LoadOutcome(LoadOutcome.Type.DB_ONLY, value));
        }
    }

}
