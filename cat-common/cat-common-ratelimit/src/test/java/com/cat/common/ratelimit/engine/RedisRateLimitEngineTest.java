package com.cat.common.ratelimit.engine;

import com.cat.common.ratelimit.enums.FallbackStrategy;
import com.cat.common.ratelimit.enums.RateLimitAlgorithm;
import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.model.RateLimitRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Redis Lua 限流引擎 L1 单元测试（Mock StringRedisTemplate 校验 Key 前缀隔离、脚本参数与结果映射）
 */
@DisplayName("RedisRateLimitEngine 单元测试")
class RedisRateLimitEngineTest {

    @Test
    @DisplayName("令牌桶/滑动窗口/固定窗口应拼接服务前缀并正确解析放行与拒绝结果")
    @SuppressWarnings("unchecked")
    void shouldBuildPrefixedKeyAndParseLuaResultsForAllAlgorithms() {
        // given
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        RedisRateLimitEngine engine = new RedisRateLimitEngine(template, "joker-box", () -> 1_700_000_000_000L, true);

        // 1. 令牌桶放行
        when(template.execute(any(RedisScript.class), anyList(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(1L, 9L, 0L));
        RateLimitRule tbRule = new RateLimitRule(
                "api:query", 10L, 60_000L, 10L,
                RateLimitAlgorithm.TOKEN_BUCKET, FallbackStrategy.LOCAL, false, "", true);

        RateLimitDecision tbDecision = engine.tryAcquire("tb:api:query:u:1", tbRule, 1L);
        assertThat(tbDecision.allowed()).isTrue();
        assertThat(tbDecision.limit()).isEqualTo(10L);
        assertThat(tbDecision.remaining()).isEqualTo(9L);

        ArgumentCaptor<List<String>> keysCaptor = ArgumentCaptor.forClass(List.class);
        verify(template).execute(any(RedisScript.class), keysCaptor.capture(), any(), any(), any(), any(), any());
        assertThat(keysCaptor.getValue()).containsExactly("joker-box:ratelimit:tb:api:query:u:1");

        // 2. 滑动窗口拒绝
        when(template.execute(any(RedisScript.class), anyList(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(0L, 0L, 4500L));
        RateLimitRule swRule = new RateLimitRule(
                "auth:login", 5L, 60_000L, 5L,
                RateLimitAlgorithm.SLIDING_WINDOW, FallbackStrategy.LOCAL, false, "", true);

        RateLimitDecision swDecision = engine.tryAcquire("sw:auth:login:ip:1.2.3.4", swRule, 1L);
        assertThat(swDecision.allowed()).isFalse();
        assertThat(swDecision.retryAfterMillis()).isEqualTo(4500L);
        assertThat(swDecision.retryAfterSeconds()).isEqualTo(5L);

        // 3. 固定窗口放行
        when(template.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenReturn(List.of(1L, 4L, 0L));
        RateLimitRule fwRule = new RateLimitRule(
                "fast", 5L, 10_000L, 5L,
                RateLimitAlgorithm.FIXED_WINDOW, FallbackStrategy.LOCAL, false, "", true);

        RateLimitDecision fwDecision = engine.tryAcquire("fw:fast:global", fwRule, 1L);
        assertThat(fwDecision.allowed()).isTrue();
        assertThat(fwDecision.remaining()).isEqualTo(4L);
    }

    @Test
    @DisplayName("Redis 脚本返回空或格式非法时应抛出异常供外层熔断器接管降级")
    @SuppressWarnings("unchecked")
    void shouldThrowWhenLuaResultInvalid() {
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        when(template.execute(any(RedisScript.class), anyList(), any(), any(), any())).thenReturn(null);

        RedisRateLimitEngine engine = new RedisRateLimitEngine(template, "joker-box");
        RateLimitRule fwRule = new RateLimitRule(
                "fast", 5L, 10_000L, 5L,
                RateLimitAlgorithm.FIXED_WINDOW, FallbackStrategy.LOCAL, false, "", true);

        assertThatThrownBy(() -> engine.tryAcquire("fw:fast:global", fwRule, 1L))
                .isInstanceOf(IllegalStateException.class);
    }

}
