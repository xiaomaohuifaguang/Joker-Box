package com.cat.common.exception;

import com.cat.common.model.response.HttpResultStatus;
import lombok.Getter;

/**
 * 请求触发限流时抛出的标准异常（HTTP 429 Too Many Requests）。
 * <p>
 * 携带限流配额元信息，供 {@code GlobalExceptionHandler} 统一回写 {@code Retry-After} 与 {@code X-RateLimit-*} 响应头。
 */
@Getter
public class RateLimitException extends BaseBusinessException {

    /**
     * 标准限流响应头常量（供 Web 异常处理、CORS 暴露与限流拦截器共享）
     */
    public static final String HEADER_LIMIT = "X-RateLimit-Limit";
    public static final String HEADER_REMAINING = "X-RateLimit-Remaining";
    public static final String HEADER_RESET = "X-RateLimit-Reset";
    public static final String HEADER_RETRY_AFTER = "Retry-After";

    /**
     * 当前规则配额上限（<= 0 表示未提供）
     */
    private final long limit;

    /**
     * 当前剩余可用配额（最小为 0）
     */
    private final long remaining;

    /**
     * 建议客户端重试等待秒数（<= 0 表示未提供）
     */
    private final long retryAfterSeconds;

    /**
     * 配额重置的 Unix Epoch 秒时间戳（<= 0 表示未提供）
     */
    private final long resetEpochSeconds;

    public RateLimitException() {
        this(HttpResultStatus.TOO_MANY_REQUESTS.msg(), 0L, 0L, 0L, 0L);
    }

    public RateLimitException(String message) {
        this(message, 0L, 0L, 0L, 0L);
    }

    public RateLimitException(String message, long retryAfterSeconds) {
        this(message, 0L, 0L, retryAfterSeconds, 0L);
    }

    public RateLimitException(String message,
                              long limit,
                              long remaining,
                              long retryAfterSeconds,
                              long resetEpochSeconds) {
        super(HttpResultStatus.TOO_MANY_REQUESTS,
                (message == null || message.isBlank()) ? HttpResultStatus.TOO_MANY_REQUESTS.msg() : message);
        this.limit = Math.max(0L, limit);
        this.remaining = Math.max(0L, remaining);
        this.retryAfterSeconds = Math.max(0L, retryAfterSeconds);
        this.resetEpochSeconds = Math.max(0L, resetEpochSeconds);
    }

}
