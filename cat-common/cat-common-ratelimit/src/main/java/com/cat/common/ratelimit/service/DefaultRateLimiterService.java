package com.cat.common.ratelimit.service;

import com.cat.common.exception.RateLimitException;
import com.cat.common.ratelimit.config.RateLimitProperties;
import com.cat.common.ratelimit.engine.LocalRateLimitEngine;
import com.cat.common.ratelimit.engine.RateLimitEngine;
import com.cat.common.ratelimit.enums.FallbackStrategy;
import com.cat.common.ratelimit.enums.RateLimitMode;
import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.model.RateLimitRequest;
import com.cat.common.ratelimit.model.RateLimitRule;
import com.cat.common.ratelimit.spi.RateLimitSubjectProvider;
import com.cat.common.ratelimit.support.KeySanitizer;
import com.cat.common.ratelimit.support.RateLimitCircuitBreaker;
import com.cat.common.ratelimit.support.RateLimitMetricsRecorder;
import com.cat.common.ratelimit.support.RateLimitedLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * {@link RateLimiterService} 默认实现：
 * <ul>
 *   <li>支持 YAML {@code overrides} 同名覆盖（可动态调大/调小/关闭注解与编程式规则）；</li>
 *   <li>支持 IP 白名单与管理员豁免；</li>
 *   <li>优先使用 Redis Lua 引擎，结合无锁熔断器与 {@link FallbackStrategy} 实现故障平滑降级；</li>
 *   <li>内置限频告警日志与可选 Micrometer 指标上报。</li>
 * </ul>
 */
public class DefaultRateLimiterService implements RateLimiterService {

    private static final Logger log = LoggerFactory.getLogger(DefaultRateLimiterService.class);

    private final RateLimitProperties properties;
    private final RateLimitEngine redisEngine;
    private final LocalRateLimitEngine localEngine;
    private final RateLimitSubjectProvider subjectProvider;
    private final RateLimitMetricsRecorder metricsRecorder;
    private final RateLimitCircuitBreaker circuitBreaker;
    private final RateLimitedLogger rateLimitedLogger;
    private final Set<String> whitelistIpSet;
    private final LongSupplier clockMillis;

    public DefaultRateLimiterService(RateLimitProperties properties,
                                     RateLimitEngine redisEngine,
                                     LocalRateLimitEngine localEngine,
                                     RateLimitSubjectProvider subjectProvider,
                                     RateLimitMetricsRecorder metricsRecorder) {
        this(properties, redisEngine, localEngine, subjectProvider, metricsRecorder, System::currentTimeMillis);
    }

    public DefaultRateLimiterService(RateLimitProperties properties,
                                     RateLimitEngine redisEngine,
                                     LocalRateLimitEngine localEngine,
                                     RateLimitSubjectProvider subjectProvider,
                                     RateLimitMetricsRecorder metricsRecorder,
                                     LongSupplier clockMillis) {
        this.properties = properties == null ? new RateLimitProperties() : properties;
        this.redisEngine = redisEngine;
        this.localEngine = localEngine == null
                ? new LocalRateLimitEngine(this.properties.getMaxLocalKeys(), clockMillis)
                : localEngine;
        this.subjectProvider = subjectProvider;
        this.metricsRecorder = metricsRecorder == null ? RateLimitMetricsRecorder.NOOP : metricsRecorder;
        this.clockMillis = clockMillis == null ? System::currentTimeMillis : clockMillis;

        RateLimitProperties.CircuitBreaker cb = this.properties.getCircuitBreaker();
        this.circuitBreaker = new RateLimitCircuitBreaker(
                cb == null ? 5 : cb.getFailureThreshold(),
                TimeUnit.SECONDS.toMillis(cb == null ? 15L : cb.getOpenSeconds()),
                this.clockMillis
        );
        this.rateLimitedLogger = new RateLimitedLogger(
                log,
                TimeUnit.SECONDS.toMillis(Math.max(1L, this.properties.getLogIntervalSeconds())),
                this.clockMillis
        );
        if (this.properties.getWhitelistIps() == null || this.properties.getWhitelistIps().isEmpty()) {
            this.whitelistIpSet = Collections.emptySet();
        } else {
            Set<String> normalized = new HashSet<>();
            for (String ip : this.properties.getWhitelistIps()) {
                if (ip != null && !ip.isBlank()) {
                    normalized.add(ip.trim());
                }
            }
            this.whitelistIpSet = Collections.unmodifiableSet(normalized);
        }
    }

    @Override
    public RateLimitDecision tryAcquire(RateLimitRequest request) {
        return tryAcquire(request.toRule(), request.subjectKey(), request.requested(), request.applyOverride());
    }

    @Override
    public RateLimitDecision acquireOrThrow(RateLimitRequest request) {
        return acquireOrThrow(request.toRule(), request.subjectKey(), request.requested(), request.applyOverride());
    }

    @Override
    public RateLimitRule resolveEffectiveRule(RateLimitRule baseRule, boolean applyOverride) {
        if (!applyOverride || baseRule == null) {
            return baseRule;
        }
        Map<String, RateLimitProperties.RuleOverride> overrides = properties.getOverrides();
        if (overrides == null || overrides.isEmpty()) {
            return baseRule;
        }
        RateLimitProperties.RuleOverride override = overrides.get(baseRule.name());
        return override == null ? baseRule : override.merge(baseRule);
    }

    @Override
    public RateLimitDecision tryAcquire(RateLimitRule rule, String subjectKey, long requested, boolean applyOverride) {
        if (!properties.isEnabled()) {
            return RateLimitDecision.bypassed();
        }
        RateLimitRule effectiveRule = resolveEffectiveRule(rule, applyOverride);
        if (!effectiveRule.enabled()) {
            return RateLimitDecision.bypassed();
        }
        if (isWhitelistedIp()) {
            return RateLimitDecision.bypassed();
        }
        if (effectiveRule.skipAdmin() && subjectProvider != null && subjectProvider.isAdmin()) {
            return RateLimitDecision.bypassed();
        }

        String logicalKey = buildLogicalKey(effectiveRule, subjectKey);
        if (properties.getMode() == RateLimitMode.LOCAL || redisEngine == null) {
            RateLimitDecision decision = localEngine.tryAcquire(logicalKey, effectiveRule, requested);
            recordOutcome(effectiveRule.name(), decision);
            return decision;
        }

        return executeWithCircuitBreaker(logicalKey, effectiveRule, requested);
    }

    @Override
    public RateLimitDecision acquireOrThrow(RateLimitRule rule, String subjectKey, long requested, boolean applyOverride) {
        RateLimitRule effectiveRule = resolveEffectiveRule(rule, applyOverride);
        RateLimitDecision decision = tryAcquire(effectiveRule, subjectKey, requested, false);
        if (!decision.allowed()) {
            rateLimitedLogger.warn("rejected:" + effectiveRule.name(),
                    "触发限流 rule=" + effectiveRule.name()
                            + ", subject=" + KeySanitizer.sanitize(subjectKey, "global")
                            + ", limit=" + decision.limit()
                            + ", retryAfterSec=" + decision.retryAfterSeconds()
                            + ", degraded=" + decision.degraded());
            String message = (effectiveRule.message() != null && !effectiveRule.message().isBlank())
                    ? effectiveRule.message()
                    : properties.getDefaultMessage();
            throw new RateLimitException(
                    message,
                    decision.limit(),
                    decision.remaining(),
                    decision.retryAfterSeconds(),
                    decision.resetEpochSeconds()
            );
        }
        return decision;
    }

    private RateLimitDecision executeWithCircuitBreaker(String logicalKey, RateLimitRule rule, long requested) {
        if (!circuitBreaker.allowRequest()) {
            rateLimitedLogger.warn("circuit-open",
                    "Redis 限流熔断打开中，执行降级策略 fallback=" + resolveFallback(rule) + ", rule=" + rule.name());
            return degrade(logicalKey, rule, requested);
        }
        try {
            RateLimitDecision decision = redisEngine.tryAcquire(logicalKey, rule, requested);
            circuitBreaker.recordSuccess();
            recordOutcome(rule.name(), decision);
            return decision;
        } catch (RuntimeException ex) {
            boolean opened = circuitBreaker.recordFailure();
            rateLimitedLogger.error("redis-error",
                    "Redis 限流执行异常(熔断状态=" + (opened ? "OPEN" : "CLOSED") + ")，降级策略="
                            + resolveFallback(rule) + ", rule=" + rule.name(),
                    ex);
            return degrade(logicalKey, rule, requested);
        }
    }

    private RateLimitDecision degrade(String logicalKey, RateLimitRule rule, long requested) {
        FallbackStrategy strategy = resolveFallback(rule);
        RateLimitDecision decision = switch (strategy) {
            case ALLOW -> {
                long nowMs = clockMillis.getAsLong();
                long limit = rule.effectiveLimit();
                long reset = (nowMs + rule.windowMillis() + 999L) / 1000L;
                yield RateLimitDecision.allowed(limit, limit, reset, true);
            }
            case DENY -> {
                long nowMs = clockMillis.getAsLong();
                long retryAfterMs = Math.min(rule.windowMillis(), 60_000L);
                long reset = (nowMs + retryAfterMs + 999L) / 1000L;
                yield RateLimitDecision.rejected(rule.effectiveLimit(), 0L, retryAfterMs, reset, true);
            }
            case LOCAL, DEFAULT -> {
                RateLimitDecision local = localEngine.tryAcquire(logicalKey, rule, requested);
                yield new RateLimitDecision(
                        local.allowed(),
                        local.limit(),
                        local.remaining(),
                        local.retryAfterMillis(),
                        local.resetEpochSeconds(),
                        true
                );
            }
        };
        recordOutcome(rule.name(), decision);
        return decision;
    }

    private FallbackStrategy resolveFallback(RateLimitRule rule) {
        FallbackStrategy strategy = rule.fallback();
        if (strategy == null || strategy == FallbackStrategy.DEFAULT) {
            strategy = properties.getDefaultFallback();
        }
        return (strategy == null || strategy == FallbackStrategy.DEFAULT) ? FallbackStrategy.LOCAL : strategy;
    }

    private boolean isWhitelistedIp() {
        if (whitelistIpSet.isEmpty() || subjectProvider == null) {
            return false;
        }
        String clientIp = subjectProvider.getClientIp();
        return clientIp != null && !clientIp.isBlank() && whitelistIpSet.contains(clientIp.trim());
    }

    private String buildLogicalKey(RateLimitRule rule, String subjectKey) {
        String safeName = KeySanitizer.sanitize(rule.name(), "default");
        String safeSubject = KeySanitizer.sanitize(subjectKey, "global");
        return rule.algorithm().keyCode() + ":" + safeName + ":" + safeSubject;
    }

    private void recordOutcome(String resource, RateLimitDecision decision) {
        String outcome;
        if (decision.degraded()) {
            outcome = decision.allowed() ? "degraded_allowed" : "degraded_rejected";
        } else {
            outcome = decision.allowed() ? "allowed" : "rejected";
        }
        metricsRecorder.record(resource, outcome);
    }

}
