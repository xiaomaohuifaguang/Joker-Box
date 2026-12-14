package com.cat.common.ratelimit.support;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/**
 * 基于 Micrometer 的限流指标记录器（指标名 {@code cat.ratelimit.requests}）
 */
public class MicrometerRateLimitMetricsRecorder implements RateLimitMetricsRecorder {

    public static final String METRIC_NAME = "cat.ratelimit.requests";

    private final MeterRegistry meterRegistry;

    public MicrometerRateLimitMetricsRecorder(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Override
    public void record(String resource, String outcome) {
        Counter.builder(METRIC_NAME)
                .tag("resource", resource == null ? "unknown" : resource)
                .tag("outcome", outcome == null ? "unknown" : outcome)
                .register(meterRegistry)
                .increment();
    }

}
