package com.cat.common.ratelimit.model;

import com.cat.common.ratelimit.enums.FallbackStrategy;
import com.cat.common.ratelimit.enums.RateLimitAlgorithm;

import java.time.Duration;

/**
 * 标准化限流规则（不可变值对象，供注解、YAML 路径规则与编程式 API 统一流转）
 */
public record RateLimitRule(
        String name,
        long permits,
        long windowMillis,
        long burstCapacity,
        RateLimitAlgorithm algorithm,
        FallbackStrategy fallback,
        boolean skipAdmin,
        String message,
        boolean enabled
) {

    public RateLimitRule {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("限流规则名称不能为空");
        }
        if (permits <= 0L) {
            throw new IllegalArgumentException("限流配额 permits 必须大于 0: " + permits);
        }
        if (windowMillis <= 0L) {
            throw new IllegalArgumentException("限流窗口 windowMillis 必须大于 0: " + windowMillis);
        }
        algorithm = algorithm == null ? RateLimitAlgorithm.TOKEN_BUCKET : algorithm;
        fallback = fallback == null ? FallbackStrategy.DEFAULT : fallback;
        burstCapacity = burstCapacity > 0L ? burstCapacity : permits;
    }

    /**
     * 当前算法对应的对外限额上限（令牌桶取突发容量，其余算法取窗口配额）
     */
    public long effectiveLimit() {
        return algorithm == RateLimitAlgorithm.TOKEN_BUCKET ? burstCapacity : permits;
    }

    public static RateLimitRule of(String name, long permits, Duration window) {
        return new RateLimitRule(
                name,
                permits,
                window.toMillis(),
                permits,
                RateLimitAlgorithm.TOKEN_BUCKET,
                FallbackStrategy.DEFAULT,
                false,
                "",
                true
        );
    }

}
