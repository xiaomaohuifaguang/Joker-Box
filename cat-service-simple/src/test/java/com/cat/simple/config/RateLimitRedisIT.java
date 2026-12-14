package com.cat.simple.config;

import com.cat.common.ratelimit.engine.RedisRateLimitEngine;
import com.cat.common.ratelimit.enums.FallbackStrategy;
import com.cat.common.ratelimit.enums.RateLimitAlgorithm;
import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.model.RateLimitRule;
import com.cat.simple.support.CatCacheIT;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * L2 联调测试（仅手工按需运行，不参与 mvn test/package）：
 * 连接真实 Redis 验证令牌桶、滑动窗口、固定窗口三个 Lua 脚本的原子性与有限 PTTL（确保零永不过期 Key）。
 */
@CatCacheIT
@DisplayName("RedisRateLimitEngine Lua 脚本联调测试")
class RateLimitRedisIT {

    @Autowired
    private RedisRateLimitEngine redisRateLimitEngine;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private final List<String> redisKeysToClean = new ArrayList<>();

    @AfterEach
    void tearDown() {
        if (!redisKeysToClean.isEmpty()) {
            stringRedisTemplate.delete(redisKeysToClean);
            redisKeysToClean.clear();
        }
    }

    private String uniqueLogicalKey(String prefix) {
        String logicalKey = prefix + ":" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        redisKeysToClean.add(redisRateLimitEngine.buildRedisKey(logicalKey));
        return logicalKey;
    }

    @Test
    @DisplayName("令牌桶 / 滑动窗口 / 固定窗口 Lua 脚本均应精准限流并强制设置有限过期时间")
    void allThreeLuaScriptsShouldEnforceQuotaAndSetFiniteTtl() {
        for (RateLimitAlgorithm algorithm : RateLimitAlgorithm.values()) {
            String logicalKey = uniqueLogicalKey(algorithm.keyCode() + ":it-test");
            String fullRedisKey = redisRateLimitEngine.buildRedisKey(logicalKey);
            RateLimitRule rule = new RateLimitRule(
                    "it-" + algorithm.keyCode(), 2L, 30_000L, 2L,
                    algorithm, FallbackStrategy.LOCAL, false, "", true);

            // 前 2 次放行
            RateLimitDecision d1 = redisRateLimitEngine.tryAcquire(logicalKey, rule, 1L);
            RateLimitDecision d2 = redisRateLimitEngine.tryAcquire(logicalKey, rule, 1L);
            assertThat(d1.allowed()).as(algorithm + " 第1次").isTrue();
            assertThat(d2.allowed()).as(algorithm + " 第2次").isTrue();

            // 第 3 次被拒
            RateLimitDecision d3 = redisRateLimitEngine.tryAcquire(logicalKey, rule, 1L);
            assertThat(d3.allowed()).as(algorithm + " 第3次").isFalse();
            assertThat(d3.retryAfterSeconds()).isGreaterThanOrEqualTo(1L);

            // 红线核验：Redis Key 必须带有有限 TTL（PTTL > 0，禁止 -1 永不过期）
            Long pttl = stringRedisTemplate.getExpire(fullRedisKey, TimeUnit.MILLISECONDS);
            assertThat(pttl).as(algorithm + " PTTL 必须有限").isNotNull().isPositive();
        }
    }

}
