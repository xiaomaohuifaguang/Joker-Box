package com.cat.common.ratelimit.aop;

import com.cat.common.ratelimit.annotation.RateLimit;
import com.cat.common.ratelimit.annotation.RateLimits;
import com.cat.common.ratelimit.config.RateLimitProperties;
import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.model.RateLimitRule;
import com.cat.common.ratelimit.service.RateLimiterService;
import com.cat.common.ratelimit.support.DimensionKeyResolver;
import com.cat.common.ratelimit.support.RateLimitResponseHeaderRecorder;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 声明式 {@link RateLimit} / {@link RateLimits} AOP 切面。
 * <p>
 * 规则执行约定（方案 A）：
 * <ul>
 *   <li>同时收集目标方法与目标类上的注解（同名规则方法级优先于类级，不同名规则全部叠加）；</li>
 *   <li>多条规则按维度细粒度优先顺序（{@code SPEL -> CUSTOM -> USER -> USER_OR_IP -> IP -> GLOBAL}）依次校验；</li>
 *   <li>自动通过 {@code cat.ratelimit.overrides.<name>} 合并 YAML 覆写配置（YAML 优先级高于注解，支持动态调大/调小或关闭）；</li>
 *   <li>放行时若处于 Web 上下文，按最紧张剩余配额回写 {@code X-RateLimit-*} 响应头。</li>
 * </ul>
 */
@Aspect
@Order(-100)
public class RateLimitAspect {

    private final RateLimitProperties properties;
    private final RateLimiterService rateLimiterService;
    private final DimensionKeyResolver dimensionKeyResolver;
    private final RateLimitResponseHeaderRecorder headerRecorder;

    public RateLimitAspect(RateLimitProperties properties,
                           RateLimiterService rateLimiterService,
                           DimensionKeyResolver dimensionKeyResolver,
                           RateLimitResponseHeaderRecorder headerRecorder) {
        this.properties = properties;
        this.rateLimiterService = rateLimiterService;
        this.dimensionKeyResolver = dimensionKeyResolver;
        this.headerRecorder = headerRecorder == null ? RateLimitResponseHeaderRecorder.NOOP : headerRecorder;
    }

    @Around("@annotation(com.cat.common.ratelimit.annotation.RateLimit)"
            + " || @annotation(com.cat.common.ratelimit.annotation.RateLimits)"
            + " || @within(com.cat.common.ratelimit.annotation.RateLimit)"
            + " || @within(com.cat.common.ratelimit.annotation.RateLimits)")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        if (!properties.isEnabled()) {
            return joinPoint.proceed();
        }
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Class<?> targetClass = joinPoint.getTarget() != null
                ? joinPoint.getTarget().getClass()
                : signature.getDeclaringType();
        Method specificMethod = AopUtils.getMostSpecificMethod(signature.getMethod(), targetClass);

        List<ResolvedAnnotationRule> rules = collectRules(targetClass, specificMethod);
        if (rules.isEmpty()) {
            return joinPoint.proceed();
        }

        // 按维度细粒度优先排序
        rules.sort(Comparator.comparingInt(r -> r.annotation().dimension().order()));

        Object[] args = joinPoint.getArgs();
        for (ResolvedAnnotationRule item : rules) {
            RateLimit annotation = item.annotation();
            String subjectKey = dimensionKeyResolver.resolve(
                    annotation.dimension(), annotation.key(), specificMethod, args);
            RateLimitDecision decision = rateLimiterService.acquireOrThrow(item.rule(), subjectKey, 1L, true);
            headerRecorder.record(decision);
        }

        return joinPoint.proceed();
    }

    private List<ResolvedAnnotationRule> collectRules(Class<?> targetClass, Method method) {
        Set<RateLimit> methodAnnotations = AnnotatedElementUtils.getMergedRepeatableAnnotations(
                method, RateLimit.class, RateLimits.class);
        Set<RateLimit> classAnnotations = AnnotatedElementUtils.getMergedRepeatableAnnotations(
                targetClass, RateLimit.class, RateLimits.class);
        if (methodAnnotations.isEmpty() && classAnnotations.isEmpty()) {
            return List.of();
        }

        String defaultName = targetClass.getSimpleName() + "#" + method.getName();
        Map<String, ResolvedAnnotationRule> mergedByName = new LinkedHashMap<>();

        // 先放类级规则，再放方法级规则（方法级同 name 覆盖类级）
        int classIdx = 0;
        for (RateLimit ann : classAnnotations) {
            String name = resolveRuleName(ann, defaultName + ":type" + (classIdx == 0 ? "" : ":" + classIdx));
            classIdx++;
            mergedByName.put(name, new ResolvedAnnotationRule(ann, toRule(ann, name)));
        }

        int methodIdx = 0;
        for (RateLimit ann : methodAnnotations) {
            String fallbackName = methodIdx == 0 ? defaultName : defaultName + ":" + methodIdx;
            String name = resolveRuleName(ann, fallbackName);
            methodIdx++;
            mergedByName.put(name, new ResolvedAnnotationRule(ann, toRule(ann, name)));
        }
        return new ArrayList<>(mergedByName.values());
    }

    private static String resolveRuleName(RateLimit annotation, String fallbackName) {
        String raw = annotation.name();
        return (raw == null || raw.isBlank()) ? fallbackName : raw.trim();
    }

    private static RateLimitRule toRule(RateLimit ann, String name) {
        long windowMs = ann.unit().toMillis(ann.window());
        return new RateLimitRule(
                name,
                ann.permits(),
                windowMs,
                ann.burstCapacity(),
                ann.algorithm(),
                ann.fallback(),
                ann.skipAdmin(),
                ann.message(),
                true
        );
    }

    private record ResolvedAnnotationRule(RateLimit annotation, RateLimitRule rule) {
    }

}
