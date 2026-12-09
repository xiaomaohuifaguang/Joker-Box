package com.cat.simple.cache;

import com.cat.common.cache.CacheService;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.support.CatCacheIT;
import com.cat.simple.support.TestSecuritySupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * L2 样板（Redis 缓存联调测试）：
 * 所有 Key 自动带 {@code joker-box-it:} 前缀、随机后缀与 30s 短 TTL，并在 {@code @AfterEach} 清理，绝不污染业务缓存。
 */
@CatCacheIT
@DisplayName("RedisCacheService 缓存联调测试")
class RedisCacheServiceIT {

    private static final Duration SHORT_TTL = Duration.ofSeconds(30);

    @Autowired
    private CacheService cacheService;

    private final List<String> keysToClean = new ArrayList<>();

    @AfterEach
    void tearDown() {
        keysToClean.forEach(cacheService::delete);
        keysToClean.clear();
    }

    private String uniqueKey(String prefix) {
        String key = prefix + ":" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        keysToClean.add(key);
        return key;
    }

    @Test
    @DisplayName("对象写入、反序列化读取、TTL 与删除应正常工作")
    void shouldSetGetExpireAndDeleteObject() {
        // given
        String key = uniqueKey("login-user");
        LoginUser expected = TestSecuritySupport.defaultUser();

        // when
        cacheService.set(key, expected, SHORT_TTL);
        LoginUser actual = cacheService.get(key, LoginUser.class);
        Long ttlSeconds = cacheService.getExpire(key);

        // then
        assertThat(actual).isEqualTo(expected);
        assertThat(ttlSeconds).isNotNull().isPositive();

        assertThat(cacheService.delete(key)).isTrue();
        assertThat(cacheService.hasKey(key)).isFalse();
    }

    @Test
    @DisplayName("getOrLoad 回源返回 null 时应写入空值短缓存，二次读取不再回源")
    void getOrLoadShouldCacheNullValueToPreventPenetration() {
        // given
        String key = uniqueKey("null-guard");
        AtomicInteger loadCount = new AtomicInteger(0);

        // when
        LoginUser first = cacheService.getOrLoad(key, LoginUser.class, SHORT_TTL, () -> {
            loadCount.incrementAndGet();
            return null;
        });
        LoginUser second = cacheService.getOrLoad(key, LoginUser.class, SHORT_TTL, () -> {
            loadCount.incrementAndGet();
            return TestSecuritySupport.defaultUser();
        });

        // then
        assertThat(first).isNull();
        assertThat(second).isNull();
        assertThat(loadCount.get()).isEqualTo(1);
        assertThat(cacheService.hasKey(key)).isTrue();
    }

    @Test
    @DisplayName("ZSet 多端令牌写入、过期淘汰与 FIFO 淘汰应正常工作")
    void shouldSupportZSetOperationsForMultiDeviceTokens() {
        // given
        String key = uniqueKey("tokens");
        long now = System.currentTimeMillis();

        // when
        cacheService.zAdd(key, "jti-expired", now - 10_000L);
        cacheService.zAdd(key, "jti-old", now + 60_000L);
        cacheService.zAdd(key, "jti-new", now + 120_000L);
        cacheService.expire(key, SHORT_TTL);

        // 清理过期令牌
        long expiredRemoved = cacheService.zRemoveRangeByScore(key, Double.NEGATIVE_INFINITY, now);
        // FIFO 淘汰最早剩余令牌（仅留 1 个）
        long fifoRemoved = cacheService.zRemoveRange(key, 0, 0);

        // then
        assertThat(expiredRemoved).isEqualTo(1L);
        assertThat(fifoRemoved).isEqualTo(1L);
        assertThat(cacheService.zCard(key)).isEqualTo(1L);
        assertThat(cacheService.zScore(key, "jti-old")).isNull();
        assertThat(cacheService.zScore(key, "jti-new")).isNotNull();
    }

}
