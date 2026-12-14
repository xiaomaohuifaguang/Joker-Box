package com.cat.common.ratelimit.support;

import com.cat.common.ratelimit.spi.RateLimitSubjectProvider;

/**
 * 非 Web / 无安全上下文环境下的兜底主体提供者
 */
public class NoopRateLimitSubjectProvider implements RateLimitSubjectProvider {

    @Override
    public String getUserId() {
        return null;
    }

    @Override
    public boolean isAdmin() {
        return false;
    }

    @Override
    public String getClientIp() {
        return null;
    }

}
