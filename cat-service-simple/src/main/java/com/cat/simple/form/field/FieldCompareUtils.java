package com.cat.simple.form.field;

import com.cat.simple.system.model.vo.OrgTreeVO;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 动态表单字段值比较核心工具
 * <p>
 * 同时提供：
 * <ul>
 *     <li>原有 19 种基础字段 100% 历史兼容的 11 运算符比较内核；</li>
 *     <li>新增 {@code ORG_ID_LIST} / {@code USER_ID_LIST} 严格集合相等、组织树从属及全包含真值表实现。</li>
 * </ul>
 */
public final class FieldCompareUtils {

    private FieldCompareUtils() {
    }

    /**
     * 历史基础字段通用 11 运算符比较（与原有 {@code LinkageEngine} 100% 保持一致）
     */
    public static boolean compareLegacy(Object actual, String condition, Object expect) {
        if (!StringUtils.hasText(condition)) {
            return false;
        }
        String op = condition.trim().toUpperCase();
        String strActual = actual == null ? "" : actual.toString();
        String strExpect = expect == null ? "" : expect.toString();
        return switch (op) {
            case FieldOperatorConstants.EQ -> Objects.equals(strActual, strExpect);
            case FieldOperatorConstants.NE -> !Objects.equals(strActual, strExpect);
            case FieldOperatorConstants.EMPTY -> isLegacyEmpty(actual);
            case FieldOperatorConstants.NOT_EMPTY -> !isLegacyEmpty(actual);
            case FieldOperatorConstants.GT, FieldOperatorConstants.LT,
                 FieldOperatorConstants.GE, FieldOperatorConstants.LE -> compareNumber(actual, op, expect);
            case FieldOperatorConstants.IN -> matchLegacyIn(actual, expect);
            case FieldOperatorConstants.NOT_IN -> matchLegacyNotIn(actual, expect);
            case FieldOperatorConstants.REGEX -> {
                if (!StringUtils.hasText(strActual) || expect == null) {
                    yield false;
                }
                try {
                    yield Pattern.matches(strExpect, strActual);
                } catch (PatternSyntaxException ex) {
                    yield false;
                }
            }
            default -> false;
        };
    }

    /**
     * 整数 ID 集合维度比较（严格按定稿真值表实现，保证 EQ/NE、IN/NOT_IN、UNDER_ORG/NOT_UNDER_ORG、EMPTY/NOT_EMPTY 100% 互逆）
     *
     * @param actualIds 实际整数 ID 集合（允许为空）
     * @param operator  条件运算符
     * @param expectRaw 目标比较值（兼容单值、数组、逗号分隔字符串）
     * @param orgTree   组织树快照（仅 {@code UNDER_ORG} / {@code NOT_UNDER_ORG} 需要）
     */
    public static boolean compareIdList(Collection<Integer> actualIds,
                                        String operator,
                                        Object expectRaw,
                                        OrgTreeVO orgTree) {
        if (!StringUtils.hasText(operator)) {
            return false;
        }
        String op = operator.trim().toUpperCase();
        Set<Integer> actualSet = toCleanIntSet(actualIds);
        Set<Integer> targetSet = parseTargetIntSet(expectRaw);

        return switch (op) {
            case FieldOperatorConstants.EMPTY -> actualSet.isEmpty();
            case FieldOperatorConstants.NOT_EMPTY -> !actualSet.isEmpty();
            case FieldOperatorConstants.EQ -> actualSet.equals(targetSet);
            case FieldOperatorConstants.NE -> !actualSet.equals(targetSet);
            case FieldOperatorConstants.IN -> hasIntersection(actualSet, targetSet);
            case FieldOperatorConstants.NOT_IN -> !hasIntersection(actualSet, targetSet);
            case FieldOperatorConstants.CONTAINS_ALL ->
                    !actualSet.isEmpty() && !targetSet.isEmpty() && actualSet.containsAll(targetSet);
            case FieldOperatorConstants.UNDER_ORG -> isUnderAnyOrg(actualSet, targetSet, orgTree);
            case FieldOperatorConstants.NOT_UNDER_ORG -> !isUnderAnyOrg(actualSet, targetSet, orgTree);
            default -> false;
        };
    }

    /**
     * 精确数值维度比较（基于 {@link BigDecimal}，严格遵循空值与互逆真值表）
     */
    public static boolean compareDecimal(BigDecimal actual, String operator, Object expectRaw) {
        if (!StringUtils.hasText(operator)) {
            return false;
        }
        String op = operator.trim().toUpperCase();
        BigDecimal target = tryParseBigDecimal(expectRaw);
        return switch (op) {
            case FieldOperatorConstants.EMPTY -> actual == null;
            case FieldOperatorConstants.NOT_EMPTY -> actual != null;
            case FieldOperatorConstants.EQ -> {
                if (actual == null && target == null) {
                    yield true;
                }
                if (actual == null || target == null) {
                    yield false;
                }
                yield actual.compareTo(target) == 0;
            }
            case FieldOperatorConstants.NE -> {
                if (actual == null && target == null) {
                    yield false;
                }
                if (actual == null || target == null) {
                    yield true;
                }
                yield actual.compareTo(target) != 0;
            }
            case FieldOperatorConstants.GT -> actual != null && target != null && actual.compareTo(target) > 0;
            case FieldOperatorConstants.GE -> actual != null && target != null && actual.compareTo(target) >= 0;
            case FieldOperatorConstants.LT -> actual != null && target != null && actual.compareTo(target) < 0;
            case FieldOperatorConstants.LE -> actual != null && target != null && actual.compareTo(target) <= 0;
            default -> false;
        };
    }

    /**
     * 字符串枚举维度比较（忽略首尾空白并转大写，保证 EQ/NE、IN/NOT_IN、EMPTY/NOT_EMPTY 严格互逆）
     */
    public static boolean compareUpperString(String actualRaw, String operator, Object expectRaw) {
        if (!StringUtils.hasText(operator)) {
            return false;
        }
        String op = operator.trim().toUpperCase();
        String actual = StringUtils.hasText(actualRaw) ? actualRaw.trim().toUpperCase() : null;
        return switch (op) {
            case FieldOperatorConstants.EMPTY -> actual == null;
            case FieldOperatorConstants.NOT_EMPTY -> actual != null;
            case FieldOperatorConstants.EQ -> {
                String target = parseSingleUpperString(expectRaw);
                yield Objects.equals(actual, target);
            }
            case FieldOperatorConstants.NE -> {
                String target = parseSingleUpperString(expectRaw);
                yield !Objects.equals(actual, target);
            }
            case FieldOperatorConstants.IN -> {
                Set<String> targetSet = parseUpperStringSet(expectRaw);
                yield actual != null && targetSet.contains(actual);
            }
            case FieldOperatorConstants.NOT_IN -> {
                Set<String> targetSet = parseUpperStringSet(expectRaw);
                yield actual == null || !targetSet.contains(actual);
            }
            default -> false;
        };
    }

    /**
     * 安全解析 {@link BigDecimal}（兼容 Number 与数字字符串，非法或空串返回 {@code null}）
     */
    public static BigDecimal tryParseBigDecimal(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof BigDecimal bd) {
            return bd;
        }
        if (raw instanceof Number n) {
            double d = n.doubleValue();
            if (!Double.isFinite(d)) {
                return null;
            }
            return new BigDecimal(n.toString());
        }
        String str = raw.toString().trim();
        if (str.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(str);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 解析大写字符串集合（兼容集合、数组、逗号分隔字符串与单值）
     */
    public static Set<String> parseUpperStringSet(Object raw) {
        if (raw == null) {
            return Collections.emptySet();
        }
        Set<String> result = new LinkedHashSet<>();
        if (raw instanceof Collection<?> col) {
            for (Object item : col) {
                if (item != null && StringUtils.hasText(item.toString())) {
                    result.add(item.toString().trim().toUpperCase());
                }
            }
        } else if (raw instanceof Object[] arr) {
            for (Object item : arr) {
                if (item != null && StringUtils.hasText(item.toString())) {
                    result.add(item.toString().trim().toUpperCase());
                }
            }
        } else {
            String str = raw.toString().trim();
            if (!str.isEmpty()) {
                for (String part : str.split(",")) {
                    if (StringUtils.hasText(part)) {
                        result.add(part.trim().toUpperCase());
                    }
                }
            }
        }
        return result;
    }

    private static String parseSingleUpperString(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Collection<?> col) {
            for (Object item : col) {
                if (item != null && StringUtils.hasText(item.toString())) {
                    return item.toString().trim().toUpperCase();
                }
            }
            return null;
        }
        String str = raw.toString().trim();
        return str.isEmpty() ? null : str.toUpperCase();
    }

    /**
     * 判断实际部门集合中是否存在至少一个部门等于目标部门或其任意层级子孙部门
     */
    public static boolean isUnderAnyOrg(Set<Integer> actualOrgIds, Set<Integer> targetOrgIds, OrgTreeVO orgTree) {
        if (actualOrgIds.isEmpty() || targetOrgIds.isEmpty()) {
            return false;
        }
        // 直接命中短路
        for (Integer actualId : actualOrgIds) {
            if (targetOrgIds.contains(actualId)) {
                return true;
            }
        }
        if (orgTree == null) {
            return false;
        }
        Map<Integer, Integer> parentMap = buildParentMap(orgTree);
        for (Integer actualId : actualOrgIds) {
            Set<Integer> visited = new HashSet<>();
            Integer cursor = parentMap.get(actualId);
            while (cursor != null && visited.add(cursor)) {
                if (targetOrgIds.contains(cursor)) {
                    return true;
                }
                cursor = parentMap.get(cursor);
            }
        }
        return false;
    }

    /**
     * 将原始对象规范解析为去重有序整数 ID 列表（兼容单值 Integer / Number / 数字字符串 / 集合 / 数组）
     */
    public static List<Integer> parseIntList(Object raw) {
        if (raw == null) {
            return Collections.emptyList();
        }
        Set<Integer> result = new LinkedHashSet<>();
        if (raw instanceof Collection<?> col) {
            for (Object item : col) {
                Integer val = tryParseInt(item);
                if (val != null) {
                    result.add(val);
                }
            }
        } else if (raw instanceof Object[] arr) {
            for (Object item : arr) {
                Integer val = tryParseInt(item);
                if (val != null) {
                    result.add(val);
                }
            }
        } else if (raw instanceof String str) {
            String trimmed = str.trim();
            if (!trimmed.isEmpty()) {
                for (String part : trimmed.split(",")) {
                    Integer val = tryParseInt(part);
                    if (val != null) {
                        result.add(val);
                    }
                }
            }
        } else {
            Integer val = tryParseInt(raw);
            if (val != null) {
                result.add(val);
            }
        }
        return new ArrayList<>(result);
    }

    /**
     * 尝试解析单个整数（不允许小数截断）
     */
    public static Integer tryParseInt(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Integer i) {
            return i;
        }
        if (raw instanceof Long l) {
            if (l < Integer.MIN_VALUE || l > Integer.MAX_VALUE) {
                return null;
            }
            return l.intValue();
        }
        if (raw instanceof Number n) {
            double d = n.doubleValue();
            if (Double.isFinite(d) && d == Math.rint(d)
                    && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE) {
                return n.intValue();
            }
            return null;
        }
        if (raw instanceof String s) {
            String trimmed = s.trim();
            if (trimmed.isEmpty()) {
                return null;
            }
            try {
                return Integer.valueOf(trimmed);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }

    /**
     * 历史基础字段判空逻辑
     */
    public static boolean isLegacyEmpty(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof String s) {
            return !StringUtils.hasText(s);
        }
        if (value instanceof Collection<?> c) {
            return c.isEmpty();
        }
        if (value instanceof Object[] arr) {
            return arr.length == 0;
        }
        if (value instanceof Map<?, ?> m) {
            return m.isEmpty();
        }
        return !StringUtils.hasText(value.toString());
    }

    /**
     * 构建组织树 childId -> parentId 映射
     */
    public static Map<Integer, Integer> buildParentMap(OrgTreeVO root) {
        Map<Integer, Integer> parentMap = new HashMap<>();
        if (root == null) {
            return parentMap;
        }
        walkParent(root, parentMap);
        return parentMap;
    }

    private static void walkParent(OrgTreeVO node, Map<Integer, Integer> parentMap) {
        if (node == null || node.getId() == null || CollectionUtils.isEmpty(node.getChildren())) {
            return;
        }
        for (OrgTreeVO child : node.getChildren()) {
            if (child != null && child.getId() != null) {
                parentMap.put(child.getId(), node.getId());
                walkParent(child, parentMap);
            }
        }
    }

    private static Set<Integer> toCleanIntSet(Collection<Integer> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptySet();
        }
        Set<Integer> set = new LinkedHashSet<>();
        for (Integer id : ids) {
            if (id != null) {
                set.add(id);
            }
        }
        return set;
    }

    private static Set<Integer> parseTargetIntSet(Object expectRaw) {
        List<Integer> list = parseIntList(expectRaw);
        return list.isEmpty() ? Collections.emptySet() : new LinkedHashSet<>(list);
    }

    private static boolean hasIntersection(Set<Integer> a, Set<Integer> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        for (Integer item : a) {
            if (b.contains(item)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchLegacyIn(Object actual, Object expect) {
        List<?> actualList = toCollectionIfMulti(actual);
        List<?> expectList = toCollectionIfMulti(expect);
        if (actualList != null) {
            if (expectList != null) {
                return actualList.stream().anyMatch(expectList::contains);
            }
            return actualList.stream().anyMatch(item -> Objects.equals(item, expect));
        }
        if (expectList != null) {
            return expectList.contains(actual);
        }
        return Objects.equals(actual, expect);
    }

    private static boolean matchLegacyNotIn(Object actual, Object expect) {
        List<?> actualList = toCollectionIfMulti(actual);
        List<?> expectList = toCollectionIfMulti(expect);
        if (actualList != null) {
            if (expectList != null) {
                return actualList.stream().noneMatch(expectList::contains);
            }
            return actualList.stream().noneMatch(item -> Objects.equals(item, expect));
        }
        if (expectList != null) {
            return !expectList.contains(actual);
        }
        return !Objects.equals(actual, expect);
    }

    private static List<?> toCollectionIfMulti(Object value) {
        if (value instanceof Collection<?> c) {
            return List.copyOf(c);
        }
        if (value instanceof Object[] arr) {
            return Arrays.asList(arr);
        }
        return null;
    }

    private static boolean compareNumber(Object actual, String condition, Object expect) {
        if (actual == null || expect == null) {
            return false;
        }
        try {
            double a = Double.parseDouble(actual.toString());
            double e = Double.parseDouble(expect.toString());
            return switch (condition) {
                case FieldOperatorConstants.GT -> a > e;
                case FieldOperatorConstants.LT -> a < e;
                case FieldOperatorConstants.GE -> a >= e;
                case FieldOperatorConstants.LE -> a <= e;
                default -> false;
            };
        } catch (NumberFormatException ex) {
            return false;
        }
    }

}
