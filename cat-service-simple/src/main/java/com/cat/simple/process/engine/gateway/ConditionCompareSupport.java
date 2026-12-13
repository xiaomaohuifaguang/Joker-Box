package com.cat.simple.process.engine.gateway;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.mapper.handler.ProcessJsonCodec;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntPredicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 流程网关条件比较内核
 * <p>
 * 统一封装语义相等、{@link BigDecimal} 优先数值/同类型 {@link Comparable} 大小比较、
 * 多格式候选集解析、空值判断与带容量上限的正则编译缓存。
 * </p>
 */
@Slf4j
public final class ConditionCompareSupport {

    private static final int MAX_PATTERN_CACHE_SIZE = 256;
    private static final ConcurrentHashMap<String, Pattern> PATTERN_CACHE = new ConcurrentHashMap<>();

    private ConditionCompareSupport() {
    }

    /**
     * 语义相等：null 安全 + BigDecimal 数值跨类型相等 + 布尔忽略大小写 + 字符串兜底
     */
    public static boolean semanticEquals(Object a, Object b) {
        if (Objects.equals(a, b)) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        BigDecimal ba = toBigDecimalSafely(a);
        BigDecimal bb = toBigDecimalSafely(b);
        if (ba != null && bb != null) {
            return ba.compareTo(bb) == 0;
        }
        if (isBooleanLike(a) && isBooleanLike(b)) {
            return Boolean.parseBoolean(String.valueOf(a).trim())
                    == Boolean.parseBoolean(String.valueOf(b).trim());
        }
        return String.valueOf(a).equals(String.valueOf(b));
    }

    /**
     * 大小关系比较：优先按 BigDecimal 比较，其次按同类型 Comparable 比较，类型不兼容直接报错
     */
    @SuppressWarnings("unchecked")
    public static boolean compareRelational(Object actualValue, Object expectedValue,
                                            String symbol, IntPredicate matcher) {
        if (actualValue == null || expectedValue == null) {
            return false;
        }
        BigDecimal actualBd = toBigDecimalSafely(actualValue);
        BigDecimal expectedBd = toBigDecimalSafely(expectedValue);
        if (actualBd != null && expectedBd != null) {
            return matcher.test(actualBd.compareTo(expectedBd));
        }
        if (actualValue instanceof Comparable<?> && actualValue.getClass().equals(expectedValue.getClass())) {
            return matcher.test(((Comparable<Object>) actualValue).compareTo(expectedValue));
        }
        throw new BaseBusinessException(String.format(
                "网关条件无法比较: %s(%s) %s %s(%s)",
                actualValue, actualValue.getClass().getSimpleName(),
                symbol,
                expectedValue, expectedValue.getClass().getSimpleName()));
    }

    /**
     * 安全解析数值（支持 Number 与数字字符串），无法解析返回 {@code null}
     */
    public static BigDecimal toBigDecimalSafely(Object obj) {
        if (obj instanceof BigDecimal bd) {
            return bd;
        }
        if (obj instanceof Number) {
            return new BigDecimal(obj.toString());
        }
        if (obj instanceof String str) {
            String trimmed = str.trim();
            if (trimmed.isEmpty()) {
                return null;
            }
            try {
                return new BigDecimal(trimmed);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    public static boolean isBooleanLike(Object obj) {
        if (obj instanceof Boolean) {
            return true;
        }
        if (obj instanceof String s) {
            String trimmed = s.trim();
            return "true".equalsIgnoreCase(trimmed) || "false".equalsIgnoreCase(trimmed);
        }
        return false;
    }

    /**
     * 将 Collection / 数组 / JSON 数组字符串 / 逗号分隔字符串 / 单值统一展开为候选列表
     */
    public static List<Object> parseCandidates(Object expectedValue) {
        if (expectedValue == null) {
            return Collections.emptyList();
        }
        if (expectedValue instanceof Collection<?> col) {
            return new ArrayList<>(col);
        }
        if (expectedValue.getClass().isArray()) {
            int len = Array.getLength(expectedValue);
            List<Object> list = new ArrayList<>(len);
            for (int i = 0; i < len; i++) {
                list.add(Array.get(expectedValue, i));
            }
            return list;
        }
        if (expectedValue instanceof String raw) {
            String str = raw.trim();
            if (str.isEmpty()) {
                return Collections.emptyList();
            }
            if (str.startsWith("[")) {
                try {
                    return ProcessJsonCodec.MAPPER.readValue(str, new TypeReference<>() {
                    });
                } catch (Exception e) {
                    log.warn("网关条件候选值 JSON 解析失败，按单值处理: [{}], 原因: {}", str, e.getMessage());
                    return Collections.singletonList(str);
                }
            }
            String[] parts = str.split(",");
            List<Object> list = new ArrayList<>(parts.length);
            for (String part : parts) {
                list.add(part.trim());
            }
            return list;
        }
        return Collections.singletonList(expectedValue);
    }

    /**
     * 判断候选集中是否存在与实际值语义相等的元素（{@code IN} 语义）
     */
    public static boolean containsCandidate(Object actualValue, Object expectedValue) {
        if (actualValue == null || expectedValue == null) {
            return false;
        }
        List<Object> candidates = parseCandidates(expectedValue);
        for (Object candidate : candidates) {
            if (semanticEquals(actualValue, candidate)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 空值判断：null、空字符串、空集合、空 Map、空 Optional、空数组均视为空
     */
    public static boolean isEmptyValue(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof CharSequence cs) {
            return cs.isEmpty();
        }
        if (value instanceof Collection<?> col) {
            return col.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return map.isEmpty();
        }
        if (value instanceof Optional<?> opt) {
            return opt.isEmpty();
        }
        if (value.getClass().isArray()) {
            return Array.getLength(value) == 0;
        }
        return false;
    }

    /**
     * 正则全匹配（带上限 256 的 Pattern 缓存，非法正则显式抛错）
     */
    public static boolean matchesRegex(Object actualValue, Object expectedValue) {
        if (actualValue == null || expectedValue == null) {
            return false;
        }
        String regex = String.valueOf(expectedValue);
        if (regex.isEmpty()) {
            return false;
        }
        Pattern pattern = compileCached(regex);
        return pattern.matcher(String.valueOf(actualValue)).matches();
    }

    private static Pattern compileCached(String regex) {
        Pattern cached = PATTERN_CACHE.get(regex);
        if (cached != null) {
            return cached;
        }
        Pattern compiled;
        try {
            compiled = Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            throw new BaseBusinessException("网关条件正则表达式非法: " + regex);
        }
        if (PATTERN_CACHE.size() >= MAX_PATTERN_CACHE_SIZE) {
            PATTERN_CACHE.clear();
        }
        PATTERN_CACHE.putIfAbsent(regex, compiled);
        return compiled;
    }

}
