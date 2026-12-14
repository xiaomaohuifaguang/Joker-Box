package com.cat.common.ratelimit.support;

import com.cat.common.ratelimit.enums.LimitDimension;
import com.cat.common.ratelimit.spi.RateLimitKeyResolver;
import com.cat.common.ratelimit.spi.RateLimitSubjectProvider;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;

/**
 * 统一维度键解析器：将 {@link LimitDimension} 转为标准化主体标识（供 AOP 切面与 Web 拦截器共享）
 */
public class DimensionKeyResolver {

    private static final String ANONYMOUS = "anonymous";

    private final RateLimitSubjectProvider subjectProvider;
    private final SpelKeyEvaluator spelKeyEvaluator;
    private final Map<String, RateLimitKeyResolver> customResolvers;

    public DimensionKeyResolver(RateLimitSubjectProvider subjectProvider,
                                SpelKeyEvaluator spelKeyEvaluator,
                                Map<String, RateLimitKeyResolver> customResolvers) {
        this.subjectProvider = subjectProvider;
        this.spelKeyEvaluator = spelKeyEvaluator == null ? new SpelKeyEvaluator() : spelKeyEvaluator;
        this.customResolvers = customResolvers == null ? Collections.emptyMap() : customResolvers;
    }

    /**
     * 按指定维度解析限流主体标识
     *
     * @param dimension 维度类型
     * @param keyExpr   SPEL 表达式或 CUSTOM 解析器 Bean 名称
     * @param method    当前目标方法（拦截器场景可为 {@code null}）
     * @param args      当前方法实参（拦截器场景可为空数组）
     * @return 主体标识（已附带维度短前缀避免跨维度碰撞）
     */
    public String resolve(LimitDimension dimension, String keyExpr, Method method, Object[] args) {
        LimitDimension effective = dimension == null ? LimitDimension.USER_OR_IP : dimension;
        return switch (effective) {
            case GLOBAL -> "global";
            case IP -> "ip:" + normalizeOrFallback(subjectProvider == null ? null : subjectProvider.getClientIp(), ANONYMOUS);
            case USER -> "u:" + normalizeOrFallback(subjectProvider == null ? null : subjectProvider.getUserId(), ANONYMOUS);
            case USER_OR_IP -> resolveUserOrIp();
            case SPEL -> "spel:" + normalizeOrFallback(spelKeyEvaluator.evaluate(keyExpr, method, args), ANONYMOUS);
            case CUSTOM -> resolveCustom(keyExpr, method, args);
        };
    }

    private String resolveUserOrIp() {
        if (subjectProvider == null) {
            return "ip:" + ANONYMOUS;
        }
        String userId = subjectProvider.getUserId();
        if (userId != null && !userId.isBlank()) {
            return "u:" + userId.trim();
        }
        return "ip:" + normalizeOrFallback(subjectProvider.getClientIp(), ANONYMOUS);
    }

    private String resolveCustom(String resolverBeanName, Method method, Object[] args) {
        if (resolverBeanName == null || resolverBeanName.isBlank()) {
            throw new IllegalStateException("LimitDimension.CUSTOM 必须通过 key 指定 RateLimitKeyResolver Bean 名称");
        }
        RateLimitKeyResolver resolver = customResolvers.get(resolverBeanName.trim());
        if (resolver == null) {
            throw new IllegalStateException("未找到名为 '" + resolverBeanName + "' 的 RateLimitKeyResolver Bean");
        }
        String resolved = resolver.resolve(method, args == null ? new Object[0] : args);
        return "custom:" + normalizeOrFallback(resolved, ANONYMOUS);
    }

    private static String normalizeOrFallback(String value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }

}
