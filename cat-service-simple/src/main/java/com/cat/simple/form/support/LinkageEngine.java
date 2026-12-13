package com.cat.simple.form.support;

import com.cat.simple.form.constant.FormConstants;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.model.vo.DynamicFormLinkageNodeVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 动态表单字段联动规则评估引擎（无状态纯逻辑）。
 * <p>
 * 支持 {@code AND} / {@code OR} / {@code CONDITION} 树形嵌套条件与 11 种比较运算符，
 * 计算各目标字段最终的显隐、必填覆写、禁用、正则与栅格宽度效果。
 */
public final class LinkageEngine {

    private LinkageEngine() {
    }

    /**
     * 字段联动完整效果（含正则与栅格宽度覆写；{@code requiredOverride} 为 {@code null} 表示未触发必填覆写）
     */
    public record FieldEffect(
            boolean visible,
            boolean required,
            Boolean requiredOverride,
            boolean disabled,
            String pattern,
            String patternTips,
            Integer span
    ) {
    }

    /**
     * 计算全部受影响字段的完整联动效果
     *
     * @param rules 联动规则列表（按 {@code sortOrder} 有序，{@code conditionTree} 已组装成树）
     * @param data  当前表单提交数据
     * @return {@code fieldId -> FieldEffect}
     */
    public static Map<String, FieldEffect> evalFieldEffects(List<DynamicFormLinkageRuleVO> rules,
                                                            Map<String, Object> data) {
        if (CollectionUtils.isEmpty(rules) || data == null) {
            return Collections.emptyMap();
        }
        Map<String, MutableEffect> effects = new HashMap<>();
        for (DynamicFormLinkageRuleVO rule : rules) {
            if (Boolean.FALSE.equals(rule.getEnable()) || CollectionUtils.isEmpty(rule.getConditionTree())) {
                continue;
            }
            DynamicFormLinkageNodeVO root = rule.getConditionTree().getFirst();
            if (evaluateNode(root, data)) {
                MutableEffect effect = effects.computeIfAbsent(rule.getTargetFieldId(), k -> new MutableEffect());
                applyAction(effect, rule.getActionType(), rule.getActionValue());
            }
        }

        Map<String, FieldEffect> result = new HashMap<>(effects.size());
        for (Map.Entry<String, MutableEffect> entry : effects.entrySet()) {
            MutableEffect eff = entry.getValue();
            result.put(entry.getKey(), new FieldEffect(
                    eff.visible,
                    Boolean.TRUE.equals(eff.requiredOverride),
                    eff.requiredOverride,
                    eff.disabled,
                    eff.pattern,
                    eff.patternTips,
                    eff.span
            ));
        }
        return result;
    }

    private static boolean evaluateNode(DynamicFormLinkageNodeVO node, Map<String, Object> data) {
        if (node == null) {
            return false;
        }
        if (FormConstants.NODE_TYPE_CONDITION.equals(node.getNodeType())) {
            return match(data.get(node.getTriggerFieldId()), node.getTriggerCondition(), node.getTriggerValue());
        }
        List<DynamicFormLinkageNodeVO> children = node.getChildren();
        if (CollectionUtils.isEmpty(children)) {
            return true;
        }
        boolean isAnd = FormConstants.NODE_TYPE_AND.equals(node.getNodeType());
        for (DynamicFormLinkageNodeVO child : children) {
            boolean childResult = evaluateNode(child, data);
            if (isAnd && !childResult) {
                return false;
            }
            if (!isAnd && childResult) {
                return true;
            }
        }
        return isAnd;
    }

    private static void applyAction(MutableEffect effect, DynamicFormLinkageActionType actionType, Object actionValue) {
        if (actionType == null) {
            return;
        }
        switch (actionType) {
            case SHOW -> effect.visible = true;
            case HIDE -> effect.visible = false;
            case REQUIRED -> effect.requiredOverride = (actionValue == null || !Boolean.FALSE.equals(actionValue));
            case DISABLED -> effect.disabled = (actionValue == null || !Boolean.FALSE.equals(actionValue));
            case ENABLED -> effect.disabled = false;
            case SET_PATTERN -> {
                if (actionValue instanceof Map<?, ?> m) {
                    Object pat = m.get("pattern");
                    Object tips = m.get("patternTips");
                    effect.pattern = pat == null ? null : String.valueOf(pat);
                    effect.patternTips = tips == null ? null : String.valueOf(tips);
                } else if (actionValue instanceof String s) {
                    effect.pattern = s;
                }
            }
            case SET_SPAN -> {
                if (actionValue instanceof Number n) {
                    effect.span = n.intValue();
                } else if (actionValue instanceof Map<?, ?> m && m.get("span") instanceof Number n) {
                    effect.span = n.intValue();
                }
            }
            default -> {
                // OPTION / VALUE 由前端运行时处理，不影响服务端显隐/校验状态
            }
        }
    }

    private static boolean match(Object actual, String condition, Object expect) {
        if (!StringUtils.hasText(condition)) {
            return false;
        }
        String strActual = actual == null ? "" : actual.toString();
        String strExpect = expect == null ? "" : expect.toString();
        return switch (condition) {
            case "EQ" -> Objects.equals(strActual, strExpect);
            case "NE" -> !Objects.equals(strActual, strExpect);
            case "EMPTY" -> isEmptyValue(actual);
            case "NOT_EMPTY" -> !isEmptyValue(actual);
            case "GT", "LT", "GE", "LE" -> compareNumber(actual, condition, expect);
            case "IN" -> matchIn(actual, expect);
            case "NOT_IN" -> matchNotIn(actual, expect);
            case "REGEX" -> {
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

    private static boolean matchIn(Object actual, Object expect) {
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

    private static boolean matchNotIn(Object actual, Object expect) {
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
                case "GT" -> a > e;
                case "LT" -> a < e;
                case "GE" -> a >= e;
                case "LE" -> a <= e;
                default -> false;
            };
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private static boolean isEmptyValue(Object value) {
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
        return !StringUtils.hasText(value.toString());
    }

    private static final class MutableEffect {
        boolean visible = true;
        Boolean requiredOverride;
        boolean disabled = false;
        String pattern;
        String patternTips;
        Integer span;
    }

}
