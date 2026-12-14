package com.cat.common.ratelimit.model;

import com.cat.common.ratelimit.enums.FallbackStrategy;
import com.cat.common.ratelimit.enums.RateLimitAlgorithm;

import java.time.Duration;

/**
 * 编程式限流请求参数（通过 {@code RateLimiterService#tryAcquire} 或 {@code acquireOrThrow} 执行）。
 * <p>
 * 默认开启 {@code applyOverride = true}，当 YAML 中存在同名 {@code cat.ratelimit.overrides.<name>} 时，
 * 会自动覆盖本请求中的配额、窗口、算法、降级策略或开关，实现不改代码动态调参。
 */
public record RateLimitRequest(
        String name,
        String subjectKey,
        long permits,
        long windowMillis,
        long burstCapacity,
        long requested,
        RateLimitAlgorithm algorithm,
        FallbackStrategy fallback,
        boolean skipAdmin,
        String message,
        boolean applyOverride
) {

    public RateLimitRequest {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("限流规则名称不能为空");
        }
        if (permits <= 0L) {
            throw new IllegalArgumentException("限流配额 permits 必须大于 0");
        }
        if (windowMillis <= 0L) {
            throw new IllegalArgumentException("限流窗口 windowMillis 必须大于 0");
        }
        if (requested <= 0L) {
            throw new IllegalArgumentException("单次扣减配额 requested 必须大于 0");
        }
        subjectKey = (subjectKey == null || subjectKey.isBlank()) ? "global" : subjectKey;
        algorithm = algorithm == null ? RateLimitAlgorithm.TOKEN_BUCKET : algorithm;
        fallback = fallback == null ? FallbackStrategy.DEFAULT : fallback;
        burstCapacity = burstCapacity > 0L ? burstCapacity : permits;
    }

    public static RateLimitRequest of(String name, String subjectKey, long permits, Duration window) {
        return new RateLimitRequest(
                name, subjectKey, permits, window.toMillis(), permits, 1L,
                RateLimitAlgorithm.TOKEN_BUCKET, FallbackStrategy.DEFAULT, false, "", true
        );
    }

    public static RateLimitRequest of(String name, String subjectKey, long permits, Duration window, RateLimitAlgorithm algorithm) {
        return new RateLimitRequest(
                name, subjectKey, permits, window.toMillis(), permits, 1L,
                algorithm, FallbackStrategy.DEFAULT, false, "", true
        );
    }

    public static Builder builder(String name, long permits, Duration window) {
        return new Builder(name, permits, window);
    }

    public RateLimitRule toRule() {
        return new RateLimitRule(name, permits, windowMillis, burstCapacity, algorithm, fallback, skipAdmin, message, true);
    }

    public static final class Builder {
        private final String name;
        private final long permits;
        private final long windowMillis;
        private String subjectKey = "global";
        private long burstCapacity;
        private long requested = 1L;
        private RateLimitAlgorithm algorithm = RateLimitAlgorithm.TOKEN_BUCKET;
        private FallbackStrategy fallback = FallbackStrategy.DEFAULT;
        private boolean skipAdmin;
        private String message = "";
        private boolean applyOverride = true;

        private Builder(String name, long permits, Duration window) {
            if (window == null) {
                throw new IllegalArgumentException("限流窗口 window 不能为空");
            }
            this.name = name;
            this.permits = permits;
            this.windowMillis = window.toMillis();
        }

        public Builder subjectKey(String subjectKey) {
            this.subjectKey = subjectKey;
            return this;
        }

        public Builder burstCapacity(long burstCapacity) {
            this.burstCapacity = burstCapacity;
            return this;
        }

        public Builder requested(long requested) {
            this.requested = requested;
            return this;
        }

        public Builder algorithm(RateLimitAlgorithm algorithm) {
            this.algorithm = algorithm;
            return this;
        }

        public Builder fallback(FallbackStrategy fallback) {
            this.fallback = fallback;
            return this;
        }

        public Builder skipAdmin(boolean skipAdmin) {
            this.skipAdmin = skipAdmin;
            return this;
        }

        public Builder message(String message) {
            this.message = message;
            return this;
        }

        public Builder applyOverride(boolean applyOverride) {
            this.applyOverride = applyOverride;
            return this;
        }

        public RateLimitRequest build() {
            return new RateLimitRequest(
                    name, subjectKey, permits, windowMillis, burstCapacity, requested,
                    algorithm, fallback, skipAdmin, message, applyOverride
            );
        }
    }

}
