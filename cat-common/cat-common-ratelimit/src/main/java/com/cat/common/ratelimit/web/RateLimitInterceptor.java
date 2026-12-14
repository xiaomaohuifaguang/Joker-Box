package com.cat.common.ratelimit.web;

import com.cat.common.ratelimit.annotation.RateLimit;
import com.cat.common.ratelimit.annotation.RateLimits;
import com.cat.common.ratelimit.config.RateLimitProperties;
import com.cat.common.ratelimit.enums.LimitDimension;
import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.model.RateLimitRule;
import com.cat.common.ratelimit.service.RateLimiterService;
import com.cat.common.ratelimit.spi.RateLimitRuleProvider;
import com.cat.common.ratelimit.support.DimensionKeyResolver;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpMethod;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * YAML 全局/路径限流拦截器（在 Spring Security 鉴权之后、Controller 方法执行之前生效）：
 * <ul>
 *   <li>跳过 {@link DispatcherType#ASYNC} / {@link DispatcherType#ERROR} 及 {@code OPTIONS} 预检，防止 SSE 流式接口重复扣减；</li>
 *   <li>内置放行文档与健康检查路径；</li>
 *   <li>若目标方法或类上任意 {@link RateLimit} 标注了 {@code ignoreGlobal = true}，显式豁免全局规则；</li>
 *   <li>多条命中规则按细粒度优先顺序叠加（AND）校验，并回写标准 {@code X-RateLimit-*} 响应头。</li>
 * </ul>
 */
public class RateLimitInterceptor implements HandlerInterceptor {

    private static final List<String> BUILTIN_EXCLUDES = List.of(
            "/doc.html",
            "/webjars/**",
            "/favicon.ico",
            "/v3/api-docs/**",
            "/actuator/health",
            "/error"
    );

    private final RateLimitProperties properties;
    private final RateLimitRuleProvider ruleProvider;
    private final RateLimiterService rateLimiterService;
    private final DimensionKeyResolver dimensionKeyResolver;
    private final RateLimitHeaderWriter headerWriter;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();
    private final ConcurrentHashMap<Method, Boolean> ignoreGlobalCache = new ConcurrentHashMap<>();

    public RateLimitInterceptor(RateLimitProperties properties,
                                RateLimitRuleProvider ruleProvider,
                                RateLimiterService rateLimiterService,
                                DimensionKeyResolver dimensionKeyResolver,
                                RateLimitHeaderWriter headerWriter) {
        this.properties = properties;
        this.ruleProvider = ruleProvider;
        this.rateLimiterService = rateLimiterService;
        this.dimensionKeyResolver = dimensionKeyResolver;
        this.headerWriter = headerWriter;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!properties.isEnabled()) {
            return true;
        }
        DispatcherType dispatcherType = request.getDispatcherType();
        if (dispatcherType == DispatcherType.ASYNC || dispatcherType == DispatcherType.ERROR) {
            return true;
        }
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }

        List<RateLimitProperties.GlobalRule> allRules = ruleProvider.getGlobalRules();
        if (allRules == null || allRules.isEmpty()) {
            return true;
        }

        // 仅针对已映射的合法业务处理器执行，若标注 ignoreGlobal=true 则显式豁免全局规则
        Method targetMethod = null;
        if (handler instanceof HandlerMethod handlerMethod) {
            targetMethod = handlerMethod.getMethod();
            if (shouldIgnoreGlobal(handlerMethod)) {
                return true;
            }
        }

        String path = resolveMatchPath(request);
        if (matchesAny(BUILTIN_EXCLUDES, path)) {
            return true;
        }

        List<RateLimitProperties.GlobalRule> matched = new ArrayList<>();
        String httpMethod = request.getMethod();
        for (RateLimitProperties.GlobalRule rule : allRules) {
            if (rule == null || !rule.isEnabled()) {
                continue;
            }
            if (matchesRule(rule, httpMethod, path)) {
                matched.add(rule);
            }
        }
        if (matched.isEmpty()) {
            return true;
        }

        // 按维度细粒度优先排序（USER/USER_OR_IP/IP -> GLOBAL），任一超限立即抛出 RateLimitException
        matched.sort(Comparator.comparingInt(r ->
                (r.getDimension() == null ? LimitDimension.USER_OR_IP : r.getDimension()).order()));

        for (RateLimitProperties.GlobalRule globalRule : matched) {
            RateLimitRule standardRule = globalRule.toRule();
            String subjectKey = dimensionKeyResolver.resolve(
                    globalRule.getDimension(), globalRule.getKey(), targetMethod, new Object[0]);
            RateLimitDecision decision = rateLimiterService.acquireOrThrow(standardRule, subjectKey, 1L, true);
            headerWriter.write(response, decision);
        }
        return true;
    }

    private boolean shouldIgnoreGlobal(HandlerMethod handlerMethod) {
        return ignoreGlobalCache.computeIfAbsent(handlerMethod.getMethod(), method -> {
            Set<RateLimit> methodAnnotations = AnnotatedElementUtils.getMergedRepeatableAnnotations(
                    method, RateLimit.class, RateLimits.class);
            for (RateLimit annotation : methodAnnotations) {
                if (annotation.ignoreGlobal()) {
                    return true;
                }
            }
            Set<RateLimit> typeAnnotations = AnnotatedElementUtils.getMergedRepeatableAnnotations(
                    handlerMethod.getBeanType(), RateLimit.class, RateLimits.class);
            for (RateLimit annotation : typeAnnotations) {
                if (annotation.ignoreGlobal()) {
                    return true;
                }
            }
            return false;
        });
    }

    private boolean matchesRule(RateLimitProperties.GlobalRule rule, String httpMethod, String path) {
        if (rule.getHttpMethods() != null && !rule.getHttpMethods().isEmpty()) {
            boolean methodMatched = false;
            for (String m : rule.getHttpMethods()) {
                if (m != null && m.equalsIgnoreCase(httpMethod)) {
                    methodMatched = true;
                    break;
                }
            }
            if (!methodMatched) {
                return false;
            }
        }
        if (matchesAny(rule.getExcludePatterns(), path)) {
            return false;
        }
        List<String> includes = rule.getPathPatterns();
        if (includes == null || includes.isEmpty()) {
            return true;
        }
        return matchesAny(includes, path);
    }

    private boolean matchesAny(List<String> patterns, String path) {
        if (patterns == null || patterns.isEmpty() || path == null) {
            return false;
        }
        for (String pattern : patterns) {
            if (pattern != null && !pattern.isBlank() && pathMatcher.match(pattern.trim(), path)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 优先使用 Spring MVC 解析后的路由模板（如 {@code /user/{id}}），回退使用 servletPath
     */
    private String resolveMatchPath(HttpServletRequest request) {
        Object bestPattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (bestPattern instanceof String pattern && !pattern.isBlank()) {
            return pattern;
        }
        String servletPath = request.getServletPath();
        return (servletPath == null || servletPath.isBlank()) ? request.getRequestURI() : servletPath;
    }

}
