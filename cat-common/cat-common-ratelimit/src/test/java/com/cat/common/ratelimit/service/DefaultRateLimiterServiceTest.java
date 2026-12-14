package com.cat.common.ratelimit.service;

import com.cat.common.exception.RateLimitException;
import com.cat.common.ratelimit.config.RateLimitProperties;
import com.cat.common.ratelimit.engine.LocalRateLimitEngine;
import com.cat.common.ratelimit.engine.RateLimitEngine;
import com.cat.common.ratelimit.enums.FallbackStrategy;
import com.cat.common.ratelimit.enums.RateLimitAlgorithm;
import com.cat.common.ratelimit.enums.RateLimitMode;
import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.model.RateLimitRequest;
import com.cat.common.ratelimit.model.RateLimitRule;
import com.cat.common.ratelimit.spi.RateLimitSubjectProvider;
import com.cat.common.ratelimit.support.MicrometerRateLimitMetricsRecorder;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DefaultRateLimiterService 单元测试（覆盖 YAML overrides 覆写、熔断与降级策略、白名单/管理员豁免与指标采集）
 */
@DisplayName("DefaultRateLimiterService 单元测试")
class DefaultRateLimiterServiceTest {

    @Nested
    @DisplayName("YAML overrides 同名覆写与豁免机制")
    class OverridesAndExemptions {

        @Test
        @DisplayName("YAML overrides 应支持调大、调小、改文案或直接关闭同名规则")
        void yamlOverridesShouldAdjustOrDisableRule() {
            // given: 代码里规则为 1 次/60s，YAML override 调大为 3 次/60s 并自定义提示
            RateLimitProperties props = new RateLimitProperties();
            props.setMode(RateLimitMode.LOCAL);
            RateLimitProperties.RuleOverride scaleUp = new RateLimitProperties.RuleOverride();
            scaleUp.setPermits(3L);
            scaleUp.setMessage("YAML覆写文案");

            RateLimitProperties.RuleOverride disableRule = new RateLimitProperties.RuleOverride();
            disableRule.setEnabled(false);

            props.setOverrides(Map.of("ai:chat", scaleUp, "closed:rule", disableRule));

            AtomicLong clock = new AtomicLong(100_000L);
            DefaultRateLimiterService service = new DefaultRateLimiterService(
                    props, null, new LocalRateLimitEngine(1000, clock::get), null, null, clock::get);

            RateLimitRequest req = RateLimitRequest.of("ai:chat", "u:1", 1L, Duration.ofMinutes(1));

            // when & then: 原规则 1 次，但覆写后连续 3 次均放行
            assertThat(service.tryAcquire(req).allowed()).isTrue();
            assertThat(service.tryAcquire(req).allowed()).isTrue();
            assertThat(service.tryAcquire(req).allowed()).isTrue();
            assertThatThrownBy(() -> service.acquireOrThrow(req))
                    .isInstanceOf(RateLimitException.class)
                    .hasMessage("YAML覆写文案")
                    .satisfies(ex -> {
                        RateLimitException rle = (RateLimitException) ex;
                        assertThat(rle.getCode()).isEqualTo(429L);
                        assertThat(rle.getLimit()).isEqualTo(3L);
                        assertThat(rle.getRetryAfterSeconds()).isGreaterThanOrEqualTo(1L);
                    });

            // 被 YAML enabled=false 关闭的规则始终放行
            RateLimitRequest disabledReq = RateLimitRequest.of("closed:rule", "u:1", 1L, Duration.ofMinutes(1));
            for (int i = 0; i < 5; i++) {
                assertThat(service.tryAcquire(disabledReq).allowed()).isTrue();
            }
        }

        @Test
        @DisplayName("命中 IP 白名单、管理员豁免或总开关关闭时应直接放行")
        void whitelistAdminAndDisabledSwitchShouldBypass() {
            RateLimitProperties props = new RateLimitProperties();
            props.setMode(RateLimitMode.LOCAL);
            props.setWhitelistIps(List.of("127.0.0.1"));

            RateLimitSubjectProvider subject = new RateLimitSubjectProvider() {
                @Override
                public String getUserId() {
                    return "1";
                }

                @Override
                public boolean isAdmin() {
                    return true;
                }

                @Override
                public String getClientIp() {
                    return "127.0.0.1";
                }
            };
            DefaultRateLimiterService service = new DefaultRateLimiterService(
                    props, null, new LocalRateLimitEngine(1000), subject, null);

            RateLimitRequest req = RateLimitRequest.of("strict", "ip:127.0.0.1", 1L, Duration.ofMinutes(1));
            assertThat(service.tryAcquire(req).limit()).isZero();
            assertThat(service.tryAcquire(req).allowed()).isTrue();

            // 去掉白名单后验证 skipAdmin=true 豁免管理员
            RateLimitProperties props2 = new RateLimitProperties();
            props2.setMode(RateLimitMode.LOCAL);
            DefaultRateLimiterService service2 = new DefaultRateLimiterService(
                    props2, null, new LocalRateLimitEngine(1000), subject, null);
            RateLimitRequest adminBypassReq = RateLimitRequest.builder("admin-skip", 1L, Duration.ofMinutes(1))
                    .subjectKey("u:1")
                    .skipAdmin(true)
                    .build();
            assertThat(service2.tryAcquire(adminBypassReq).limit()).isZero();
            assertThat(service2.tryAcquire(adminBypassReq).allowed()).isTrue();
        }
    }

    @Nested
    @DisplayName("Redis 熔断与降级策略（LOCAL / ALLOW / DENY）")
    class CircuitBreakerAndFallback {

        @Test
        @DisplayName("Redis 连续失败达到阈值应触发熔断并降级到本地引擎，冷却期满后通过半开探针恢复")
        void redisFailureShouldTripCircuitDegradeLocallyAndRecoverViaHalfOpen() {
            // given: 失败阈值 2 次，熔断持续 10 秒
            AtomicLong clock = new AtomicLong(500_000L);
            RateLimitProperties props = new RateLimitProperties();
            props.setMode(RateLimitMode.REDIS);
            props.setDefaultFallback(FallbackStrategy.LOCAL);
            props.getCircuitBreaker().setFailureThreshold(2);
            props.getCircuitBreaker().setOpenSeconds(10L);

            RateLimitEngine redisEngine = mock(RateLimitEngine.class);
            when(redisEngine.tryAcquire(anyString(), any(RateLimitRule.class), anyLong()))
                    .thenThrow(new RuntimeException("redis down"));

            SimpleMeterRegistry registry = new SimpleMeterRegistry();
            DefaultRateLimiterService service = new DefaultRateLimiterService(
                    props,
                    redisEngine,
                    new LocalRateLimitEngine(1000, clock::get),
                    null,
                    new MicrometerRateLimitMetricsRecorder(registry),
                    clock::get
            );
            RateLimitRequest req = RateLimitRequest.of("order:create", "u:9", 2L, Duration.ofMinutes(1), RateLimitAlgorithm.FIXED_WINDOW);

            // when: 第 1、2 次调用 Redis 失败后打开熔断并降级到本地引擎放行（消耗完本地 2 个配额）
            RateLimitDecision r1 = service.tryAcquire(req);
            RateLimitDecision r2 = service.tryAcquire(req);
            assertThat(r1.allowed()).isTrue();
            assertThat(r1.degraded()).isTrue();
            assertThat(r2.allowed()).isTrue();
            assertThat(r2.degraded()).isTrue();

            // 第 3 次处于熔断打开期：不再触达 Redis，直接由本地引擎拒绝
            RateLimitDecision r3 = service.tryAcquire(req);
            assertThat(r3.allowed()).isFalse();
            assertThat(r3.degraded()).isTrue();
            verify(redisEngine, times(2)).tryAcquire(anyString(), any(RateLimitRule.class), anyLong());

            // 推进 10 秒，Redis 恢复健康 -> 半开探针成功关闭熔断
            clock.addAndGet(10_000L);
            when(redisEngine.tryAcquire(anyString(), any(RateLimitRule.class), anyLong()))
                    .thenReturn(RateLimitDecision.allowed(2L, 1L, 500_070L, false));

            RateLimitDecision recovered = service.tryAcquire(req);
            assertThat(recovered.allowed()).isTrue();
            assertThat(recovered.degraded()).isFalse();
            verify(redisEngine, times(3)).tryAcquire(anyString(), any(RateLimitRule.class), anyLong());

            // 验证指标已上报
            assertThat(registry.counter(MicrometerRateLimitMetricsRecorder.METRIC_NAME,
                    "resource", "order:create", "outcome", "degraded_allowed").count()).isEqualTo(2.0);
            assertThat(registry.counter(MicrometerRateLimitMetricsRecorder.METRIC_NAME,
                    "resource", "order:create", "outcome", "degraded_rejected").count()).isEqualTo(1.0);
            assertThat(registry.counter(MicrometerRateLimitMetricsRecorder.METRIC_NAME,
                    "resource", "order:create", "outcome", "allowed").count()).isEqualTo(1.0);
        }

        @Test
        @DisplayName("规则级 fallback=ALLOW 与 fallback=DENY 应覆盖全局默认降级策略")
        void ruleLevelAllowAndDenyFallbackShouldOverrideGlobalDefault() {
            RateLimitProperties props = new RateLimitProperties();
            props.setMode(RateLimitMode.REDIS);
            props.setDefaultFallback(FallbackStrategy.LOCAL);

            RateLimitEngine redisEngine = mock(RateLimitEngine.class);
            when(redisEngine.tryAcquire(anyString(), any(RateLimitRule.class), anyLong()))
                    .thenThrow(new RuntimeException("redis timeout"));

            DefaultRateLimiterService service = new DefaultRateLimiterService(
                    props, redisEngine, new LocalRateLimitEngine(1000), null, null);

            RateLimitRequest allowReq = RateLimitRequest.builder("public:read", 1L, Duration.ofMinutes(1))
                    .fallback(FallbackStrategy.ALLOW)
                    .build();
            assertThat(service.tryAcquire(allowReq).allowed()).isTrue();
            assertThat(service.tryAcquire(allowReq).allowed()).isTrue();

            RateLimitRequest denyReq = RateLimitRequest.builder("sms:send", 10L, Duration.ofMinutes(1))
                    .fallback(FallbackStrategy.DENY)
                    .build();
            RateLimitDecision denied = service.tryAcquire(denyReq);
            assertThat(denied.allowed()).isFalse();
            assertThat(denied.degraded()).isTrue();
        }
    }

}
