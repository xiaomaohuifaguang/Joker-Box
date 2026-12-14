package com.cat.common.ratelimit.support;

/**
 * 限流指标记录器抽象（解耦 Micrometer；未引入 actuator/micrometer 时自动回退为无操作实现）
 */
public interface RateLimitMetricsRecorder {

    RateLimitMetricsRecorder NOOP = (resource, outcome) -> {
    };

    /**
     * 记录一次限流判定结果
     *
     * @param resource 限流规则名称
     * @param outcome  结果标签：{@code allowed} / {@code rejected} / {@code degraded_allowed} / {@code degraded_rejected}
     */
    void record(String resource, String outcome);

}
