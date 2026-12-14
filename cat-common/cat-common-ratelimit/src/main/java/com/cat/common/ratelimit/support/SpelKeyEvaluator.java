package com.cat.common.ratelimit.support;

import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.SimpleEvaluationContext;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 安全 SpEL 维度键解析器。
 * <p>
 * 强制使用 {@link SimpleEvaluationContext#forReadOnlyDataBinding()}，禁用静态类引用（{@code T(...)}）、
 * 构造器与任意方法调用，防止 SpEL 注入风险；同时缓存已编译的 {@link Expression} 提升热路径性能。
 */
public class SpelKeyEvaluator {

    private static final int MAX_EXPRESSION_CACHE = 1024;

    private final ExpressionParser parser = new SpelExpressionParser();
    private final ParameterNameDiscoverer nameDiscoverer = new DefaultParameterNameDiscoverer();
    private final ConcurrentHashMap<String, Expression> expressionCache = new ConcurrentHashMap<>();

    /**
     * 基于方法参数上下文求值只读 SpEL 表达式（支持 {@code #paramName}、{@code #p0}、{@code #a0} 及其嵌套属性）
     *
     * @param expressionString SpEL 表达式
     * @param method           目标方法
     * @param args             实参数组
     * @return 求值结果字符串；表达式为空或求值为 null 时返回 {@code null}
     */
    public String evaluate(String expressionString, Method method, Object[] args) {
        if (expressionString == null || expressionString.isBlank()) {
            return null;
        }
        SimpleEvaluationContext context = SimpleEvaluationContext.forReadOnlyDataBinding().build();
        Object[] safeArgs = args == null ? new Object[0] : args;
        String[] paramNames = method == null ? null : nameDiscoverer.getParameterNames(method);
        for (int i = 0; i < safeArgs.length; i++) {
            context.setVariable("p" + i, safeArgs[i]);
            context.setVariable("a" + i, safeArgs[i]);
            if (paramNames != null && i < paramNames.length && paramNames[i] != null) {
                context.setVariable(paramNames[i], safeArgs[i]);
            }
        }
        Expression expression = parseCached(expressionString);
        Object value = expression.getValue(context);
        return value == null ? null : String.valueOf(value);
    }

    private Expression parseCached(String expressionString) {
        Expression cached = expressionCache.get(expressionString);
        if (cached != null) {
            return cached;
        }
        Expression parsed = parser.parseExpression(expressionString);
        if (expressionCache.size() < MAX_EXPRESSION_CACHE) {
            expressionCache.putIfAbsent(expressionString, parsed);
        }
        return parsed;
    }

}
