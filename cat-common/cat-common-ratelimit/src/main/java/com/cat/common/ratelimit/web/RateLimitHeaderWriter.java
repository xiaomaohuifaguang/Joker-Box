package com.cat.common.ratelimit.web;

import com.cat.common.exception.RateLimitException;
import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.support.RateLimitResponseHeaderRecorder;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Servlet 响应头写入器：将限流配额信息写入 {@code X-RateLimit-Limit / Remaining / Reset}。
 * <p>
 * 同一请求叠加校验多条规则时，仅在尚未写入或新规则剩余配额更紧张时更新响应头，
 * 使调用方始终看到最接近触发限流的那条配额状态。
 */
public class RateLimitHeaderWriter implements RateLimitResponseHeaderRecorder {

    private final boolean enabled;

    public RateLimitHeaderWriter(boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public void record(RateLimitDecision decision) {
        if (!enabled || decision == null || decision.limit() <= 0L) {
            return;
        }
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes servletAttrs) {
            write(servletAttrs.getResponse(), decision);
        }
    }

    /**
     * 向指定 {@link HttpServletResponse} 写入限流响应头（支持多规则叠加保留最紧张剩余量）
     */
    public void write(HttpServletResponse response, RateLimitDecision decision) {
        if (!enabled || response == null || decision == null || decision.limit() <= 0L) {
            return;
        }
        String existingRemaining = response.getHeader(RateLimitException.HEADER_REMAINING);
        if (existingRemaining != null) {
            try {
                long prevRemaining = Long.parseLong(existingRemaining);
                if (decision.remaining() >= prevRemaining) {
                    return;
                }
            } catch (NumberFormatException ignored) {
                // 响应头非数字时直接覆写为标准值
            }
        }
        response.setHeader(RateLimitException.HEADER_LIMIT, String.valueOf(decision.limit()));
        response.setHeader(RateLimitException.HEADER_REMAINING, String.valueOf(decision.remaining()));
        if (decision.resetEpochSeconds() > 0L) {
            response.setHeader(RateLimitException.HEADER_RESET, String.valueOf(decision.resetEpochSeconds()));
        }
    }

}
