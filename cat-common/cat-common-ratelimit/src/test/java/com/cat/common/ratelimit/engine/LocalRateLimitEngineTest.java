package com.cat.common.ratelimit.engine;

import com.cat.common.ratelimit.enums.FallbackStrategy;
import com.cat.common.ratelimit.enums.RateLimitAlgorithm;
import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.model.RateLimitRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 本地内存限流引擎（令牌桶 / 滑动窗口 / 固定窗口 / 防 OOM 驱逐）L1 单元测试
 */
@DisplayName("LocalRateLimitEngine 单元测试")
class LocalRateLimitEngineTest {

    @Test
    @DisplayName("令牌桶算法应支持突发容量消耗、超限拒绝与随时间平滑补充")
    void tokenBucketShouldConsumeBurstRejectOverflowAndRefillSmoothly() {
        // given: 每 10 秒 2 个令牌，突发容量 3
        AtomicLong clock = new AtomicLong(100_000L);
        LocalRateLimitEngine engine = new LocalRateLimitEngine(1000, clock::get);
        RateLimitRule rule = new RateLimitRule(
                "tb-api", 2L, 10_000L, 3L,
                RateLimitAlgorithm.TOKEN_BUCKET, FallbackStrategy.LOCAL, false, "", true);

        // when & then: 连续突发 3 次全部放行
        RateLimitDecision d1 = engine.tryAcquire("k1", rule, 1L);
        RateLimitDecision d2 = engine.tryAcquire("k1", rule, 1L);
        RateLimitDecision d3 = engine.tryAcquire("k1", rule, 1L);
        assertThat(d1.allowed()).isTrue();
        assertThat(d1.remaining()).isEqualTo(2L);
        assertThat(d2.allowed()).isTrue();
        assertThat(d2.remaining()).isEqualTo(1L);
        assertThat(d3.allowed()).isTrue();
        assertThat(d3.remaining()).isZero();

        // 第 4 次立即被拒，建议重试约 5 秒（0.2 令牌/秒 -> 5000ms）
        RateLimitDecision d4 = engine.tryAcquire("k1", rule, 1L);
        assertThat(d4.allowed()).isFalse();
        assertThat(d4.retryAfterMillis()).isEqualTo(5000L);
        assertThat(d4.retryAfterSeconds()).isEqualTo(5L);

        // 推进 5 秒补充 1 个令牌 -> 放行
        clock.addAndGet(5000L);
        RateLimitDecision d5 = engine.tryAcquire("k1", rule, 1L);
        assertThat(d5.allowed()).isTrue();
        assertThat(d5.remaining()).isZero();
    }

    @Test
    @DisplayName("滑动窗口算法应精确按滑动时间剔除过期请求，避免固定窗口边界突刺")
    void slidingWindowShouldEvictExpiredTimestampsPrecisely() {
        // given: 10 秒内最多 2 次
        AtomicLong clock = new AtomicLong(200_000L);
        LocalRateLimitEngine engine = new LocalRateLimitEngine(1000, clock::get);
        RateLimitRule rule = new RateLimitRule(
                "sw-login", 2L, 10_000L, 2L,
                RateLimitAlgorithm.SLIDING_WINDOW, FallbackStrategy.LOCAL, false, "", true);

        // t=0 与 t=4s 各请求 1 次 -> 放行
        assertThat(engine.tryAcquire("k2", rule, 1L).allowed()).isTrue();
        clock.addAndGet(4000L);
        assertThat(engine.tryAcquire("k2", rule, 1L).allowed()).isTrue();

        // t=6s 第 3 次被拒，需等 t=0 的记录滑出（剩余 4000ms）
        clock.addAndGet(2000L);
        RateLimitDecision rejected = engine.tryAcquire("k2", rule, 1L);
        assertThat(rejected.allowed()).isFalse();
        assertThat(rejected.retryAfterMillis()).isEqualTo(4000L);

        // t=10s 第一条刚好滑出窗口 -> 放行
        clock.addAndGet(4000L);
        RateLimitDecision allowed = engine.tryAcquire("k2", rule, 1L);
        assertThat(allowed.allowed()).isTrue();
        assertThat(allowed.remaining()).isZero();
    }

    @Test
    @DisplayName("固定窗口算法应在窗口内严格计数并在跨窗口后自动清零")
    void fixedWindowShouldCountWithinWindowAndResetAfterWindow() {
        // given: 5 秒内最多 2 次
        AtomicLong clock = new AtomicLong(300_000L);
        LocalRateLimitEngine engine = new LocalRateLimitEngine(1000, clock::get);
        RateLimitRule rule = new RateLimitRule(
                "fw-fast", 2L, 5000L, 2L,
                RateLimitAlgorithm.FIXED_WINDOW, FallbackStrategy.LOCAL, false, "", true);

        assertThat(engine.tryAcquire("k3", rule, 1L).remaining()).isEqualTo(1L);
        assertThat(engine.tryAcquire("k3", rule, 1L).remaining()).isZero();

        clock.addAndGet(2000L);
        RateLimitDecision rejected = engine.tryAcquire("k3", rule, 1L);
        assertThat(rejected.allowed()).isFalse();
        assertThat(rejected.retryAfterMillis()).isEqualTo(3000L);

        // 跨过 5 秒窗口后重置
        clock.addAndGet(3000L);
        RateLimitDecision afterReset = engine.tryAcquire("k3", rule, 1L);
        assertThat(afterReset.allowed()).isTrue();
        assertThat(afterReset.remaining()).isEqualTo(1L);
    }

    @Test
    @DisplayName("本地引擎在 Key 数量达到上限时应触发驱逐保护，防止高基数维度导致 OOM")
    void localEngineShouldEvictKeysWhenMaxCapacityReached() {
        // given: 最大容量 100（最小保护值）
        AtomicLong clock = new AtomicLong(400_000L);
        LocalRateLimitEngine engine = new LocalRateLimitEngine(100, clock::get);
        RateLimitRule rule = new RateLimitRule(
                "cap-test", 10L, 1000L, 10L,
                RateLimitAlgorithm.FIXED_WINDOW, FallbackStrategy.LOCAL, false, "", true);

        // when: 写入 150 个不同 Key
        for (int i = 0; i < 150; i++) {
            engine.tryAcquire("key-" + i, rule, 1L);
        }

        // then: 活跃 Key 数量受控在上限以内
        assertThat(engine.activeKeyCount()).isLessThanOrEqualTo(100);

        // 推进时间使所有条目过期后再写入一次，应清掉过期条目
        clock.addAndGet(5000L);
        for (int i = 0; i < 100; i++) {
            engine.tryAcquire("fresh-" + i, rule, 1L);
        }
        assertThat(engine.activeKeyCount()).isLessThanOrEqualTo(100);
    }

}
