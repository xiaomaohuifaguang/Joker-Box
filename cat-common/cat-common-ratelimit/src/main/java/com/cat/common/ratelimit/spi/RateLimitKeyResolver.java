package com.cat.common.ratelimit.spi;

import java.lang.reflect.Method;

/**
 * 自定义维度（{@code LimitDimension.CUSTOM}）限流 Key 解析 SPI。
 * <p>
 * 在 {@code @RateLimit(dimension = LimitDimension.CUSTOM, key = "myResolverBeanName")} 中引用对应 Spring Bean 名称。
 */
@FunctionalInterface
public interface RateLimitKeyResolver {

    /**
     * 解析当前方法调用的限流维度标识
     *
     * @param method 当前被拦截的目标方法（非 Web 场景或拦截器调用时可能为 {@code null}）
     * @param args   方法实参数组（拦截器调用时可能为空数组）
     * @return 维度标识（返回 {@code null} 或空串时底座自动回退为 {@code anonymous}）
     */
    String resolve(Method method, Object[] args);

}
