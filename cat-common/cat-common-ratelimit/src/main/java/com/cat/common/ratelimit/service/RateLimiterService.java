package com.cat.common.ratelimit.service;

import com.cat.common.exception.RateLimitException;
import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.model.RateLimitRequest;
import com.cat.common.ratelimit.model.RateLimitRule;

/**
 * 统一限流服务门面（供编程式调用、AOP 切面与 Web 拦截器共享）
 */
public interface RateLimiterService {

    /**
     * 编程式尝试获取限流配额（不抛出限流异常，由调用方按 {@link RateLimitDecision#allowed()} 自行分支处理）
     */
    RateLimitDecision tryAcquire(RateLimitRequest request);

    /**
     * 编程式获取限流配额，超限时直接抛出 {@link RateLimitException}（HTTP 429）
     */
    RateLimitDecision acquireOrThrow(RateLimitRequest request);

    /**
     * 底层统一判定入口（供切面与拦截器复用）
     *
     * @param rule          原始限流规则
     * @param subjectKey    已解析的主体标识（如 {@code u:1001}、{@code ip:1.2.3.4}、{@code global}）
     * @param requested     本次扣减配额数（>= 1）
     * @param applyOverride 是否允许应用 {@code cat.ratelimit.overrides.<name>} 同名覆写
     * @return 判定结果
     */
    RateLimitDecision tryAcquire(RateLimitRule rule, String subjectKey, long requested, boolean applyOverride);

    /**
     * 底层统一判定并在超限时抛出 {@link RateLimitException}
     */
    RateLimitDecision acquireOrThrow(RateLimitRule rule, String subjectKey, long requested, boolean applyOverride);

    /**
     * 合并 YAML 同名覆写配置，返回最终生效的规则对象
     */
    RateLimitRule resolveEffectiveRule(RateLimitRule baseRule, boolean applyOverride);

}
