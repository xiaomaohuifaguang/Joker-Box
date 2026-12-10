package com.cat.common.cache.impl;

import com.cat.common.cache.config.CacheProperties;
import com.cat.common.exception.BaseBusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.cache.support.NullValue;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.ZSetOperations;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * RedisCacheService L1 单元测试：覆盖前缀隔离、基础数据结构、防击穿/穿透/雪崩、熔断降级与 Single-Flight。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RedisCacheService 缓存服务单元测试")
class RedisCacheServiceTest {

    @Mock
    private RedisTemplate<String, Object> redisTemplate;
    @Mock
    private ValueOperations<String, Object> valueOps;
    @Mock
    private HashOperations<String, Object, Object> hashOps;
    @Mock
    private ZSetOperations<String, Object> zSetOps;
    @Mock
    private RedissonClient redissonClient;

    private AtomicLong clock;
    private RedisCacheService cacheService;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        lenient().when(redisTemplate.opsForHash()).thenReturn(hashOps);
        lenient().when(redisTemplate.opsForZSet()).thenReturn(zSetOps);

        clock = new AtomicLong(1_000L);
        CacheProperties props = new CacheProperties();
        props.setCircuitBreakerFailureThreshold(2);
        props.setCircuitBreakerOpenSeconds(10);
        props.setNullTtlSeconds(30);
        props.setJitterMinTtlSeconds(60);
        cacheService = new RedisCacheService(redisTemplate, new ObjectMapper(), redissonClient, "joker-box", props, clock::get);
    }

    @Test
    @DisplayName("基础 String/Hash/ZSet 操作应自动拼接服务名前缀且不重复拼接")
    void basicOperationsShouldPrependServicePrefix() {
        cacheService.set("k1", "v1", Duration.ofMinutes(5));
        verify(valueOps).set("joker-box:k1", "v1", Duration.ofMinutes(5));

        when(valueOps.get("joker-box:k1")).thenReturn("v1", NullValue.INSTANCE);
        assertThat(cacheService.get("joker-box:k1", String.class)).isEqualTo("v1");
        assertThat(cacheService.get("k1", String.class)).isNull();

        when(valueOps.get("joker-box:list")).thenReturn(List.of("a", "b"));
        assertThat(cacheService.getList("list", String.class)).containsExactly("a", "b");

        when(redisTemplate.delete("joker-box:k1")).thenReturn(true);
        when(redisTemplate.hasKey("joker-box:k1")).thenReturn(true);
        when(redisTemplate.expire("joker-box:k1", Duration.ofSeconds(10))).thenReturn(true);
        when(redisTemplate.getExpire("joker-box:k1", TimeUnit.SECONDS)).thenReturn(9L);
        when(valueOps.increment("joker-box:cnt", 1L)).thenReturn(5L);
        assertThat(cacheService.delete("k1")).isTrue();
        assertThat(cacheService.hasKey("k1")).isTrue();
        assertThat(cacheService.expire("k1", 10)).isTrue();
        assertThat(cacheService.getExpire("k1")).isEqualTo(9L);
        assertThat(cacheService.increment("cnt")).isEqualTo(5L);

        cacheService.hSet("h1", "f1", "val");
        when(hashOps.get("joker-box:h1", "f1")).thenReturn("val");
        when(hashOps.hasKey("joker-box:h1", "f1")).thenReturn(true);
        assertThat(cacheService.hGet("h1", "f1", String.class)).isEqualTo("val");
        assertThat(cacheService.hHasKey("h1", "f1")).isTrue();
        cacheService.hDelete("h1", "f1");
        verify(hashOps).delete("joker-box:h1", "f1");

        when(zSetOps.add("joker-box:z1", "m1", 100.0)).thenReturn(true);
        when(zSetOps.score("joker-box:z1", "m1")).thenReturn(100.0);
        when(zSetOps.zCard("joker-box:z1")).thenReturn(1L);
        when(zSetOps.remove("joker-box:z1", "m1")).thenReturn(1L);
        when(zSetOps.removeRangeByScore("joker-box:z1", 0, 50)).thenReturn(0L);
        when(zSetOps.removeRange("joker-box:z1", 0, 1)).thenReturn(1L);
        assertThat(cacheService.zAdd("z1", "m1", 100.0)).isTrue();
        assertThat(cacheService.zScore("z1", "m1")).isEqualTo(100.0);
        assertThat(cacheService.zCard("z1")).isEqualTo(1L);
        assertThat(cacheService.zRemove("z1")).isZero();
        assertThat(cacheService.zRemove("z1", "m1")).isEqualTo(1L);
        assertThat(cacheService.zRemoveRangeByScore("z1", 0, 50)).isZero();
        assertThat(cacheService.zRemoveRange("z1", 0, 1)).isEqualTo(1L);
    }

    @Test
    @DisplayName("getOrLoad 应支持缓存命中、空值短缓存命中、回源写缓存（含抖动）及防穿透空值回写")
    void getOrLoadShouldHandleHitNullMarkerAndJitterWrite() throws Exception {
        // 1. 缓存直接命中
        when(valueOps.get("joker-box:u:1")).thenReturn("Alice");
        AtomicInteger loads = new AtomicInteger();
        assertThat(cacheService.getOrLoad("u:1", String.class, Duration.ofMinutes(10), () -> {
            loads.incrementAndGet();
            return "DB";
        })).isEqualTo("Alice");
        assertThat(loads.get()).isZero();

        // 2. NullValue 空值短缓存命中：直接返回 null 不回源
        when(valueOps.get("joker-box:u:2")).thenReturn(NullValue.INSTANCE);
        assertThat(cacheService.getOrLoad("u:2", String.class, Duration.ofMinutes(10), () -> {
            loads.incrementAndGet();
            return "DB";
        })).isNull();
        assertThat(loads.get()).isZero();

        // 3. 未命中 -> 分布式锁 -> 双重检查未命中 -> 回源 -> 写缓存（含 0~10% 正向抖动）
        RLock lock = mock(RLock.class);
        when(redissonClient.getLock("lock:joker-box:u:3")).thenReturn(lock);
        when(lock.tryLock(anyLong(), anyLong(), eq(TimeUnit.SECONDS))).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(valueOps.get("joker-box:u:3")).thenReturn(null, (Object) null);

        String val = cacheService.getOrLoad("u:3", String.class, Duration.ofSeconds(100), () -> "Loaded");
        assertThat(val).isEqualTo("Loaded");
        ArgumentCaptor<Duration> ttlCaptor = ArgumentCaptor.forClass(Duration.class);
        verify(valueOps).set(eq("joker-box:u:3"), eq("Loaded"), ttlCaptor.capture());
        assertThat(ttlCaptor.getValue().toMillis()).isBetween(100_000L, 110_000L);
        verify(lock).unlock();

        // 4. 回源返回 null 应写入 NullValue.INSTANCE 短缓存
        RLock lock4 = mock(RLock.class);
        when(redissonClient.getLock("lock:joker-box:u:4")).thenReturn(lock4);
        when(lock4.tryLock(anyLong(), anyLong(), eq(TimeUnit.SECONDS))).thenReturn(true);
        when(lock4.isHeldByCurrentThread()).thenReturn(true);
        when(valueOps.get("joker-box:u:4")).thenReturn(null, (Object) null);

        assertThat(cacheService.getOrLoad("u:4", String.class, Duration.ofMinutes(10), () -> null)).isNull();
        verify(valueOps).set(eq("joker-box:u:4"), eq(NullValue.INSTANCE), eq(Duration.ofSeconds(30)));
    }

    @Test
    @DisplayName("Redis 连续失败应触发熔断并跳过 Redis 降级直连回源")
    void redisFailuresShouldTripCircuitBreakerAndFallbackToLoader() {
        when(valueOps.get("joker-box:cb:1")).thenThrow(new QueryTimeoutException("redis down"));

        // 第 1、2 次读取失败触发熔断
        assertThat(cacheService.getOrLoad("cb:1", String.class, Duration.ofMinutes(5), () -> "fb-1")).isEqualTo("fb-1");
        assertThat(cacheService.getOrLoad("cb:1", String.class, Duration.ofMinutes(5), () -> "fb-2")).isEqualTo("fb-2");

        // 第 3 次处于熔断打开期：不应再访问 Redis
        assertThat(cacheService.getOrLoad("cb:1", String.class, Duration.ofMinutes(5), () -> "fb-3")).isEqualTo("fb-3");
        verify(valueOps, times(2)).get("joker-box:cb:1");
    }

    @Test
    @DisplayName("高并发同 key 未命中时本机 Single-Flight 应仅执行一次回源，等待者获得独立副本")
    void singleFlightShouldDeduplicateConcurrentLoadsAndIsolateWaiterCopies() throws Exception {
        RedisCacheService noRedissonService = new RedisCacheService(
                redisTemplate, new ObjectMapper(), null, "joker-box", new CacheProperties(), clock::get);

        CountDownLatch loaderEntered = new CountDownLatch(1);
        CountDownLatch bothReadCache = new CountDownLatch(2);
        CountDownLatch releaseLoader = new CountDownLatch(1);
        AtomicInteger loaderCalls = new AtomicInteger();

        // 每次读缓存计数：第 1 次 leader 触发，第 2 次 waiter 到达后即准备进入 inFlight 等待
        when(valueOps.get("joker-box:sf:1")).thenAnswer(inv -> {
            bothReadCache.countDown();
            return null;
        });
        // 模拟写缓存失败，走 dbOnlyValue 深拷贝路径，验证 leader 与 waiter 不共享引用
        org.mockito.Mockito.doThrow(new QueryTimeoutException("write fail"))
                .when(valueOps).set(eq("joker-box:sf:1"), any(), any(Duration.class));

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<List<String>> f1 = pool.submit(() -> noRedissonService.getListOrLoad("sf:1", String.class, Duration.ofMinutes(5), () -> {
                loaderCalls.incrementAndGet();
                loaderEntered.countDown();
                try {
                    releaseLoader.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                return new java.util.ArrayList<>(List.of("x", "y"));
            }));

            assertThat(loaderEntered.await(3, TimeUnit.SECONDS)).isTrue();

            Future<List<String>> f2 = pool.submit(() -> noRedissonService.getListOrLoad("sf:1", String.class, Duration.ofMinutes(5), () -> {
                loaderCalls.incrementAndGet();
                return List.of("should-not-run");
            }));

            // 等 waiter 确定完成首次缓存读后再放行 leader，避免固定 sleep 导致抖动
            assertThat(bothReadCache.await(3, TimeUnit.SECONDS)).isTrue();
            // 让出时间片使 waiter 挂入 inFlight.putIfAbsent
            Thread.yield();
            releaseLoader.countDown();

            List<String> r1 = f1.get(3, TimeUnit.SECONDS);
            List<String> r2 = f2.get(3, TimeUnit.SECONDS);
            assertThat(loaderCalls.get()).isEqualTo(1);
            assertThat(r1).containsExactly("x", "y");
            assertThat(r2).containsExactly("x", "y");
            assertThat(r1).isNotSameAs(r2);
        }
    }

    @Test
    @DisplayName("降级回源并发超出 Semaphore 许可上限时应快速拒绝并抛出业务繁忙异常")
    void fallbackLoadShouldRejectWhenSemaphoreExhausted() throws Exception {
        CacheProperties strictProps = new CacheProperties();
        strictProps.setFallbackPermits(1);
        strictProps.setFallbackAcquireTimeoutMs(50);
        RedisCacheService limitedService = new RedisCacheService(
                redisTemplate, new ObjectMapper(), null, "joker-box", strictProps, clock::get);

        when(valueOps.get("joker-box:fb:1")).thenThrow(new QueryTimeoutException("redis down"));
        when(valueOps.get("joker-box:fb:2")).thenThrow(new QueryTimeoutException("redis down"));

        CountDownLatch permitHeld = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<String> first = pool.submit(() -> limitedService.getOrLoad("fb:1", String.class, Duration.ofMinutes(1), () -> {
                permitHeld.countDown();
                try {
                    releaseFirst.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                return "ok";
            }));

            assertThat(permitHeld.await(3, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> limitedService.getOrLoad("fb:2", String.class, Duration.ofMinutes(1), () -> "rejected"))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessage("系统繁忙，请稍后重试");

            releaseFirst.countDown();
            assertThat(first.get(3, TimeUnit.SECONDS)).isEqualTo("ok");
        }
    }

    @Test
    @DisplayName("回源业务异常应原样抛出，分布式锁等待超时且重试未命中时走降级回源")
    void businessExceptionShouldPropagateAndLockTimeoutShouldFallback() throws Exception {
        RLock lock = mock(RLock.class);
        when(redissonClient.getLock("lock:joker-box:err:1")).thenReturn(lock);
        when(lock.tryLock(anyLong(), anyLong(), eq(TimeUnit.SECONDS))).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(valueOps.get("joker-box:err:1")).thenReturn(null, (Object) null);

        assertThatThrownBy(() -> cacheService.getOrLoad("err:1", String.class, Duration.ofMinutes(5), () -> {
            throw new BaseBusinessException("业务报错");
        })).isInstanceOf(BaseBusinessException.class).hasMessage("业务报错");

        // 锁超时且二次读仍未命中 -> 降级回源
        RLock lock2 = mock(RLock.class);
        when(redissonClient.getLock("lock:joker-box:timeout:1")).thenReturn(lock2);
        when(lock2.tryLock(anyLong(), anyLong(), eq(TimeUnit.SECONDS))).thenReturn(false);
        when(valueOps.get("joker-box:timeout:1")).thenReturn(null, (Object) null);

        assertThat(cacheService.getOrLoad("timeout:1", String.class, Duration.ofMinutes(5), () -> "fallback-ok"))
                .isEqualTo("fallback-ok");
        verify(valueOps, never()).set(eq("joker-box:timeout:1"), any(), any(Duration.class));
    }

}
