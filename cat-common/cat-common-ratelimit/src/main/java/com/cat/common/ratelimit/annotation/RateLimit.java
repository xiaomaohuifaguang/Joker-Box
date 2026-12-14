package com.cat.common.ratelimit.annotation;

import com.cat.common.ratelimit.enums.FallbackStrategy;
import com.cat.common.ratelimit.enums.LimitDimension;
import com.cat.common.ratelimit.enums.RateLimitAlgorithm;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.concurrent.TimeUnit;

/**
 * 声明式接口/方法限流注解，支持同一方法通过 {@link RateLimits} 叠加多维度规则。
 * <p>
 * 生效优先级约定（方案 A）：
 * <ul>
 *   <li>与 YAML 全局/路径规则默认叠加（AND），设置 {@link #ignoreGlobal()} = {@code true} 可显式豁免全局规则；</li>
 *   <li>YAML 中存在同名 {@code cat.ratelimit.overrides.<name>} 时，以 YAML 配置覆盖本注解参数（支持动态调大/调小或关闭）。</li>
 * </ul>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Repeatable(RateLimits.class)
public @interface RateLimit {

    /**
     * 规则唯一名称（默认为空时自动生成 {@code SimpleClassName#methodName}）。
     * 显式指定名称便于多方法共享配额、监控打点与通过 {@code cat.ratelimit.overrides.<name>} 覆写。
     */
    String name() default "";

    /**
     * 限流维度
     */
    LimitDimension dimension() default LimitDimension.USER_OR_IP;

    /**
     * 维度扩展键：
     * <ul>
     *   <li>{@code dimension = SPEL} 时填写只读 SpEL 表达式（如 {@code #req.email}）；</li>
     *   <li>{@code dimension = CUSTOM} 时填写 {@code RateLimitKeyResolver} Bean 名称。</li>
     * </ul>
     */
    String key() default "";

    /**
     * 单个时间窗口内允许的请求数（须 > 0）
     */
    long permits() default 60L;

    /**
     * 时间窗口数值（须 > 0）
     */
    long window() default 60L;

    /**
     * 时间窗口单位
     */
    TimeUnit unit() default TimeUnit.SECONDS;

    /**
     * 令牌桶突发容量上限（仅 {@code TOKEN_BUCKET} 生效；<= 0 时默认等于 {@link #permits()}）
     */
    long burstCapacity() default 0L;

    /**
     * 限流算法
     */
    RateLimitAlgorithm algorithm() default RateLimitAlgorithm.TOKEN_BUCKET;

    /**
     * Redis 异常或熔断时的降级策略（默认跟随全局配置）
     */
    FallbackStrategy fallback() default FallbackStrategy.DEFAULT;

    /**
     * 是否跳过 YAML 全局/路径兜底规则（设为 {@code true} 可为高频接口单独放宽或独立限流）
     */
    boolean ignoreGlobal() default false;

    /**
     * 是否对管理员角色豁免本条限流规则（默认 {@code false}）
     */
    boolean skipAdmin() default false;

    /**
     * 触发限流时返回给调用方的提示消息（留空使用全局默认文案）
     */
    String message() default "";

}
