package com.cat.common.cache;

import com.cat.common.cache.config.CacheAutoConfiguration;
import com.cat.common.cache.support.RateLimitedLogger;
import com.cat.common.cache.support.RedisCircuitBreaker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * cat-common-cache 支撑组件（CacheKey / 熔断器 / 限频日志 / 自动装配）L1 单元测试
 */
@DisplayName("cat-common-cache 支撑组件单元测试")
class CacheSupportTest {

    @Test
    @DisplayName("CacheKey 应校验前缀与正数 TTL 并正确拼接多参业务 Key")
    void cacheKeyShouldValidateAndFormatKeyArgs() {
        assertThatThrownBy(() -> CacheKey.of("  ", Duration.ofSeconds(10)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CacheKey.of("k", Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CacheKey.of("k", Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);

        CacheKey key = CacheKey.of("login:user", Duration.ofMinutes(30));
        assertThat(key.key()).isEqualTo("login:user");
        assertThat(key.key(1001, "web")).isEqualTo("login:user:1001:web");

        CacheKey trailingColon = CacheKey.of("prefix:", Duration.ofMinutes(1));
        assertThat(trailingColon.key("a")).isEqualTo("prefix:a");
    }

    @Test
    @DisplayName("RedisCircuitBreaker 应严格按 CLOSED -> OPEN -> HALF_OPEN 单探针 -> CLOSED/REOPEN 状态机流转")
    void circuitBreakerShouldTransitionStatesProperly() {
        AtomicLong clock = new AtomicLong(1_000L);
        RedisCircuitBreaker cb = new RedisCircuitBreaker(2, 5_000L, clock::get);

        assertThat(cb.allowRequest()).isTrue();
        assertThat(cb.isOpen()).isFalse();

        // 连续 2 次失败打开熔断
        assertThat(cb.recordFailure()).isFalse();
        assertThat(cb.recordFailure()).isTrue();
        assertThat(cb.isOpen()).isTrue();
        assertThat(cb.allowRequest()).isFalse();

        // 超过打开窗口进入 HALF_OPEN：仅放行 1 个探针
        clock.addAndGet(5_000L);
        assertThat(cb.isOpen()).isFalse();
        assertThat(cb.allowRequest()).isTrue();
        assertThat(cb.allowRequest()).isFalse();

        // releaseProbe 释放后允许重新探针
        cb.releaseProbe();
        assertThat(cb.allowRequest()).isTrue();

        // 探针失败立即续开熔断
        assertThat(cb.recordFailure()).isTrue();
        assertThat(cb.isOpen()).isTrue();

        // 再过窗口后探针成功关闭熔断
        clock.addAndGet(5_000L);
        assertThat(cb.allowRequest()).isTrue();
        cb.recordSuccess();
        assertThat(cb.isOpen()).isFalse();
        assertThat(cb.allowRequest()).isTrue();
    }

    @Test
    @DisplayName("RateLimitedLogger 在周期内应抑制重复刷屏并累计抑制次数")
    void rateLimitedLoggerShouldThrottleWithinInterval() {
        Logger logger = mock(Logger.class);
        AtomicLong clock = new AtomicLong(10_000L);
        RateLimitedLogger throttled = new RateLimitedLogger(logger, 5_000L, clock::get);

        throttled.warn("TEST", "detail-1");
        throttled.warn("TEST", "detail-2");
        throttled.warn("TEST", "detail-3");
        verify(logger, times(1)).warn(anyString(), any(), any(), any(), any());

        clock.addAndGet(5_000L);
        throttled.warn("TEST", "detail-4");
        verify(logger, times(2)).warn(anyString(), any(), any(), any(), any());

        throttled.error("ERR", "boom", new RuntimeException("e"));
        throttled.error("ERR", "boom-2", new RuntimeException("e2"));
        verify(logger, times(1)).error(anyString(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("CacheAutoConfiguration 应自动装配 RedisTemplate 与 CacheService")
    void autoConfigurationShouldRegisterBeans() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(CacheAutoConfiguration.class))
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
                .withPropertyValues("spring.application.name=joker-box")
                .run(context -> {
                    assertThat(context).hasBean("redisTemplate");
                    assertThat(context).hasSingleBean(RedisTemplate.class);
                    assertThat(context).hasSingleBean(CacheService.class);
                });
    }

}
