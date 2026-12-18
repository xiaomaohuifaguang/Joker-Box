package com.cat.simple.form.support;

import com.cat.simple.form.constant.FormConstants;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.FieldCompareUtils;
import com.cat.simple.form.field.FormFieldRegistry;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormLinkageNodeVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;
import org.springframework.util.CollectionUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 动态表单字段联动规则评估引擎（无状态纯逻辑）。
 * <p>
 * 支持 {@code AND} / {@code OR} / {@code CONDITION} 树形嵌套条件、复合字段子维度路径（{@code fieldId.subKey}）
 * 与多态字段处理器语义比较，计算各目标字段最终的显隐、必填覆写、禁用、正则与栅格宽度效果。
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
     * 计算全部受影响字段的完整联动效果（无字段元数据时的向后兼容重载）
     */
    public static Map<String, FieldEffect> evalFieldEffects(List<DynamicFormLinkageRuleVO> rules,
                                                            Map<String, Object> data) {
        return evalFieldEffects(rules, data, null, null);
    }

    /**
     * 计算全部受影响字段的完整联动效果（委托给 {@link FormFieldRegistry} 按字段类型执行语义比较）
     *
     * @param rules    联动规则列表（按 {@code sortOrder} 有序，{@code conditionTree} 已组装成树）
     * @param data     当前表单提交数据
     * @param fields   表单字段定义列表（用于按字段类型分发比较器，可为 {@code null}）
     * @param registry 字段处理器注册中心（可为 {@code null}）
     * @return {@code fieldId -> FieldEffect}
     */
    public static Map<String, FieldEffect> evalFieldEffects(List<DynamicFormLinkageRuleVO> rules,
                                                            Map<String, Object> data,
                                                            List<DynamicFormFieldDO> fields,
                                                            FormFieldRegistry registry) {
        if (CollectionUtils.isEmpty(rules) || data == null) {
            return Collections.emptyMap();
        }
        Map<String, DynamicFormFieldDO> fieldMap = Collections.emptyMap();
        if (!CollectionUtils.isEmpty(fields)) {
            fieldMap = new HashMap<>(fields.size());
            for (DynamicFormFieldDO f : fields) {
                if (f != null && f.getFieldId() != null) {
                    fieldMap.put(f.getFieldId(), f);
                }
            }
        }
        FormFieldRegistry effectiveRegistry = registry == null ? FormFieldRegistry.defaultBasicRegistry() : registry;

        Map<String, MutableEffect> effects = new HashMap<>();
        for (DynamicFormLinkageRuleVO rule : rules) {
            if (Boolean.FALSE.equals(rule.getEnable()) || CollectionUtils.isEmpty(rule.getConditionTree())) {
                continue;
            }
            DynamicFormLinkageNodeVO root = rule.getConditionTree().getFirst();
            if (evaluateNode(root, data, fieldMap, effectiveRegistry)) {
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

    private static boolean evaluateNode(DynamicFormLinkageNodeVO node,
                                        Map<String, Object> data,
                                        Map<String, DynamicFormFieldDO> fieldMap,
                                        FormFieldRegistry registry) {
        if (node == null) {
            return false;
        }
        if (FormConstants.NODE_TYPE_CONDITION.equals(node.getNodeType())) {
            return evaluateCondition(node, data, fieldMap, registry);
        }
        List<DynamicFormLinkageNodeVO> children = node.getChildren();
        if (CollectionUtils.isEmpty(children)) {
            return true;
        }
        boolean isAnd = FormConstants.NODE_TYPE_AND.equals(node.getNodeType());
        for (DynamicFormLinkageNodeVO child : children) {
            boolean childResult = evaluateNode(child, data, fieldMap, registry);
            if (isAnd && !childResult) {
                return false;
            }
            if (!isAnd && childResult) {
                return true;
            }
        }
        return isAnd;
    }

    private static boolean evaluateCondition(DynamicFormLinkageNodeVO node,
                                             Map<String, Object> data,
                                             Map<String, DynamicFormFieldDO> fieldMap,
                                             FormFieldRegistry registry) {
        FormFieldRegistry.FieldPath path = FormFieldRegistry.splitFieldPath(node.getTriggerFieldId());
        DynamicFormFieldDO triggerField = fieldMap.get(path.rootFieldId());
        if (triggerField != null && registry != null) {
            AbstractFormFieldHandler<?, ?> handler = registry.findHandler(
                    triggerField.getType(), triggerField.getCustomType());
            if (handler != null) {
                Object actual = data.get(path.rootFieldId());
                return handler.compare(triggerField, actual, path.subKey(),
                        node.getTriggerCondition(), node.getTriggerValue());
            }
        }
        Object actual = data.containsKey(node.getTriggerFieldId())
                ? data.get(node.getTriggerFieldId())
                : data.get(path.rootFieldId());
        return FieldCompareUtils.compareLegacy(actual, node.getTriggerCondition(), node.getTriggerValue());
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

    private static final class MutableEffect {
        boolean visible = true;
        Boolean requiredOverride;
        boolean disabled = false;
        String pattern;
        String patternTips;
        Integer span;
    }

}
