package com.cat.common.ratelimit.model;

/**
 * 单次限流判定结果
 *
 * @param allowed           是否放行
 * @param limit             生效配额上限（<= 0 表示未受限或已豁免）
 * @param remaining         当前剩余可用配额
 * @param retryAfterMillis  被拒绝时建议等待的毫秒数（放行时为 0）
 * @param resetEpochSeconds 配额预计重置的 Unix Epoch 秒时间戳（<= 0 表示未计算）
 * @param degraded          本次判定是否经历了降级（如 Redis 故障切换至本地或放行/拒绝）
 */
public record RateLimitDecision(
        boolean allowed,
        long limit,
        long remaining,
        long retryAfterMillis,
        long resetEpochSeconds,
        boolean degraded
) {

    /**
     * 建议客户端重试的整秒数（被拒绝时至少返回 1 秒，放行时返回 0）
     */
    public long retryAfterSeconds() {
        if (allowed) {
            return 0L;
        }
        if (retryAfterMillis <= 0L) {
            return 1L;
        }
        return (retryAfterMillis + 999L) / 1000L;
    }

    public static RateLimitDecision allowed(long limit, long remaining, long resetEpochSeconds, boolean degraded) {
        return new RateLimitDecision(true, Math.max(0L, limit), Math.max(0L, remaining), 0L, Math.max(0L, resetEpochSeconds), degraded);
    }

    public static RateLimitDecision rejected(long limit, long remaining, long retryAfterMillis, long resetEpochSeconds, boolean degraded) {
        return new RateLimitDecision(false, Math.max(0L, limit), Math.max(0L, remaining), Math.max(1L, retryAfterMillis), Math.max(0L, resetEpochSeconds), degraded);
    }

    /**
     * 规则关闭、命中白名单或管理员豁免时返回直接放行结果（不写限流头）
     */
    public static RateLimitDecision bypassed() {
        return new RateLimitDecision(true, 0L, 0L, 0L, 0L, false);
    }

}
