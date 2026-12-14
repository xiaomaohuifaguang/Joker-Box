package com.cat.common.ratelimit.support;

import com.cat.common.ratelimit.model.RateLimitDecision;

/**
 * 限流响应头回写抽象（解耦 Servlet API：非 Web 环境默认 NOOP，Servlet Web 环境自动回写 {@code X-RateLimit-*}）
 */
@FunctionalInterface
public interface RateLimitResponseHeaderRecorder {

    RateLimitResponseHeaderRecorder NOOP = decision -> {
    };

    /**
     * 在请求放行后按需记录本次判定结果到响应头
     */
    void record(RateLimitDecision decision);

}
