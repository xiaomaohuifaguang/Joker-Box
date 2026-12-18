package com.cat.simple.form.support;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.constant.FormConstants;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.FormFieldRegistry;
import com.cat.simple.form.model.schema.DynamicFormOptionMapping;
import com.cat.simple.form.model.schema.DynamicFormOptionSource;
import com.cat.simple.form.model.vo.DynamicFormFieldGroupVO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageNodeVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;
import com.cat.simple.form.model.vo.DynamicFormVO;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 动态表单草稿与发布前 Schema 全量校验器（无状态纯逻辑）。
 * <p>
 * 通用结构校验由本类统一把关，各字段专属配置校验、远程数据源支持、联动条件维度/运算符校验
 * 与联动动作兼容性全部委托给 {@link FormFieldRegistry} 下对应的 {@link AbstractFormFieldHandler} 执行。
 */
public final class FormSchemaValidator {

    private FormSchemaValidator() {
    }

    /**
     * 草稿保存时的轻量级字段校验（使用默认基础注册表）
     */
    public static void validateDraftFields(List<DynamicFormFieldVO> allFields) {
        validateDraftFields(allFields, FormFieldRegistry.defaultBasicRegistry());
    }

    /**
     * 草稿保存时的轻量级字段校验（保证 fieldId 全局不重复、标题非空、customType 合法与上下限合理）
     */
    public static void validateDraftFields(List<DynamicFormFieldVO> allFields, FormFieldRegistry registry) {
        if (CollectionUtils.isEmpty(allFields)) {
            return;
        }
        FormFieldRegistry effectiveRegistry = registry == null ? FormFieldRegistry.defaultBasicRegistry() : registry;
        Set<String> seenIds = new HashSet<>();
        for (DynamicFormFieldVO field : allFields) {
            if (!StringUtils.hasText(field.getFieldId())) {
                throw new BaseBusinessException("表单项 fieldId 不能为空");
            }
            if (!seenIds.add(field.getFieldId())) {
                throw new BaseBusinessException("表单项 fieldId 存在重复: " + field.getFieldId());
            }
            if (!StringUtils.hasText(field.getTitle())) {
                throw new BaseBusinessException("表单项标题不能为空");
            }
            if (field.getMinLength() != null && field.getMaxLength() != null
                    && field.getMinLength() > field.getMaxLength()) {
                throw new BaseBusinessException("表单项校验失败: " + field.getTitle() + "（最小长度不能大于最大长度）");
            }
            if (field.getMin() != null && field.getMax() != null && field.getMin() > field.getMax()) {
                throw new BaseBusinessException("表单项校验失败: " + field.getTitle() + "（最小值不能大于最大值）");
            }
            if (field.getType() != null) {
                validateCustomTypeConsistency(field);
                AbstractFormFieldHandler<?, ?> handler = effectiveRegistry.getRequiredHandler(
                        field.getType(), field.getCustomType());
                handler.validateDraftSchema(field);
            }
        }
    }

    /**
     * 发布前 7 步全量校验（使用默认基础注册表）
     */
    public static void validateBeforeDeploy(DynamicFormVO form) {
        validateBeforeDeploy(form, FormFieldRegistry.defaultBasicRegistry());
    }

    /**
     * 发布前 7 步全量校验
     */
    public static void validateBeforeDeploy(DynamicFormVO form, FormFieldRegistry registry) {
        if (form == null) {
            throw new BaseBusinessException("表单定义不能为空");
        }
        FormFieldRegistry effectiveRegistry = registry == null ? FormFieldRegistry.defaultBasicRegistry() : registry;
        validateBasicInfo(form);

        List<DynamicFormFieldVO> allFields = new ArrayList<>();
        if (!CollectionUtils.isEmpty(form.getGroups())) {
            validateGroups(form.getGroups());
            for (DynamicFormFieldGroupVO group : form.getGroups()) {
                if (!CollectionUtils.isEmpty(group.getFields())) {
                    allFields.addAll(group.getFields());
                }
            }
        }
        if (!CollectionUtils.isEmpty(form.getFields())) {
            allFields.addAll(form.getFields());
        }
        if (allFields.isEmpty()) {
            throw new BaseBusinessException("至少需要配置一个表单字段");
        }

        validateFieldIdUniqueness(allFields);
        Map<String, DynamicFormFieldVO> fieldMap = new HashMap<>(allFields.size());
        for (DynamicFormFieldVO field : allFields) {
            validateField(field, effectiveRegistry);
            fieldMap.put(field.getFieldId(), field);
        }

        List<DynamicFormLinkageRuleVO> rules = form.getLinkageRules();
        if (!CollectionUtils.isEmpty(rules)) {
            validateLinkageRules(rules, fieldMap, effectiveRegistry);
        }
    }

    private static void validateBasicInfo(DynamicFormVO form) {
        String name = form.getName();
        if (!StringUtils.hasText(name)) {
            throw new BaseBusinessException("表单名称不能为空");
        }
        if (name.trim().length() > 64) {
            throw new BaseBusinessException("表单名称长度不能超过64字符");
        }
        if (StringUtils.hasText(form.getDescription()) && form.getDescription().length() > 500) {
            throw new BaseBusinessException("表单描述长度不能超过500字符");
        }
    }

    private static void validateGroups(List<DynamicFormFieldGroupVO> groups) {
        Set<String> groupIds = new HashSet<>();
        for (DynamicFormFieldGroupVO group : groups) {
            if (!StringUtils.hasText(group.getId())) {
                throw new BaseBusinessException("分组ID不能为空");
            }
            if (!groupIds.add(group.getId())) {
                throw new BaseBusinessException("分组ID重复: " + group.getId());
            }
            if (!StringUtils.hasText(group.getName())) {
                throw new BaseBusinessException("分组名称不能为空");
            }
            if (group.getName().trim().length() > 32) {
                throw new BaseBusinessException("分组名称长度不能超过32字符");
            }
            if (StringUtils.hasText(group.getCollapsed())
                    && !FormConstants.COLLAPSED_OPEN.equals(group.getCollapsed())
                    && !FormConstants.COLLAPSED_CLOSED.equals(group.getCollapsed())) {
                throw new BaseBusinessException("分组折叠状态只能是 0（展开）或 1（折叠）");
            }
        }
    }

    private static void validateFieldIdUniqueness(List<DynamicFormFieldVO> allFields) {
        Set<String> fieldIds = new HashSet<>();
        for (DynamicFormFieldVO field : allFields) {
            if (!StringUtils.hasText(field.getFieldId())) {
                throw new BaseBusinessException("字段ID不能为空");
            }
            if (!fieldIds.add(field.getFieldId())) {
                throw new BaseBusinessException("字段ID重复: " + field.getFieldId());
            }
        }
    }

    private static void validateField(DynamicFormFieldVO field, FormFieldRegistry registry) {
        String title = field.getTitle();
        String fieldId = field.getFieldId();
        DynamicFormFieldType type = field.getType();

        if (!fieldId.matches("^[a-zA-Z0-9_-]{1,36}$")) {
            throw new BaseBusinessException("字段ID格式错误：仅允许字母、数字、下划线或连字符，最长36字符");
        }
        if (!StringUtils.hasText(title)) {
            throw new BaseBusinessException("字段标题不能为空");
        }
        if (title.trim().length() > 32) {
            throw new BaseBusinessException("字段标题长度不能超过32字符");
        }
        if (type == null) {
            throw new BaseBusinessException("字段类型无效: null");
        }
        validateCustomTypeConsistency(field);

        if (field.getSpan() != null && (field.getSpan() < 1 || field.getSpan() > 24)) {
            throw new BaseBusinessException("字段宽度 span 需在 1-24 之间");
        }
        if (StringUtils.hasText(field.getRequired())
                && !FormConstants.REQUIRED_FALSE.equals(field.getRequired())
                && !FormConstants.REQUIRED_TRUE.equals(field.getRequired())) {
            throw new BaseBusinessException("必填标识只能是 1（必填）或 0（选填）");
        }
        if (StringUtils.hasText(field.getPattern())) {
            try {
                Pattern.compile(field.getPattern());
            } catch (PatternSyntaxException ex) {
                throw new BaseBusinessException("字段 \"" + title + "\" 的正则表达式无效");
            }
        }
        if (StringUtils.hasText(field.getPatternTips()) && field.getPatternTips().length() > 64) {
            throw new BaseBusinessException("正则提示长度不能超过64字符");
        }
        if (StringUtils.hasText(field.getPlaceholder()) && field.getPlaceholder().length() > 128) {
            throw new BaseBusinessException("占位提示长度不能超过128字符");
        }

        AbstractFormFieldHandler<?, ?> handler = registry.getRequiredHandler(type, field.getCustomType());
        validateOptionSource(field.getTitle(), handler, field.getOptionSource());
        handler.validateDeploySchema(field);
    }

    private static void validateCustomTypeConsistency(DynamicFormFieldVO field) {
        if (field.getType() == DynamicFormFieldType.CUSTOM) {
            if (!StringUtils.hasText(field.getCustomType())) {
                throw new BaseBusinessException("字段 \"" + field.getTitle() + "\" 类型为 CUSTOM 时 customType 不能为空");
            }
        } else if (StringUtils.hasText(field.getCustomType())) {
            throw new BaseBusinessException("字段 \"" + field.getTitle() + "\" 非 CUSTOM 类型不允许设置 customType");
        }
    }

    private static void validateOptionSource(String title,
                                             AbstractFormFieldHandler<?, ?> handler,
                                             DynamicFormOptionSource source) {
        if (source == null || !StringUtils.hasText(source.getType())) {
            return;
        }
        String sourceType = source.getType().trim().toUpperCase(Locale.ROOT);
        if (!FormConstants.OPTION_SOURCE_STATIC.equals(sourceType)
                && !FormConstants.OPTION_SOURCE_API.equals(sourceType)) {
            throw new BaseBusinessException("字段 \"" + title + "\" optionSource.type 只能是 STATIC 或 API");
        }
        if (FormConstants.OPTION_SOURCE_STATIC.equals(sourceType)) {
            return;
        }
        if (!handler.supportsOptionSource()) {
            throw new BaseBusinessException("字段 \"" + title + "\" 不支持远程选项数据源");
        }
        if (!StringUtils.hasText(source.getUrl())) {
            throw new BaseBusinessException("字段 \"" + title + "\" optionSource.url 不能为空");
        }
        String url = source.getUrl().trim();
        if (!url.startsWith("/") || url.startsWith("//")
                || url.regionMatches(true, 0, "http://", 0, 7)
                || url.regionMatches(true, 0, "https://", 0, 8)) {
            throw new BaseBusinessException("字段 \"" + title + "\" optionSource.url 必须是同源相对路径");
        }
        if (!StringUtils.hasText(source.getMethod())) {
            throw new BaseBusinessException("字段 \"" + title + "\" optionSource.method 不能为空");
        }
        String method = source.getMethod().trim().toUpperCase(Locale.ROOT);
        if (!"GET".equals(method) && !"POST".equals(method)) {
            throw new BaseBusinessException("字段 \"" + title + "\" optionSource.method 只能是 GET 或 POST");
        }
        if (source.getParams() != null) {
            validateJsonObject(source.getParams(), "字段 \"" + title + "\" optionSource.params");
        }
        DynamicFormOptionMapping mapping = source.getMapping();
        if (mapping == null) {
            throw new BaseBusinessException("字段 \"" + title + "\" optionSource.mapping 不能为空");
        }
        validateMappingPath(title, "listPath", mapping.getListPath(), true);
        validateMappingPath(title, "labelPath", mapping.getLabelPath(), false);
        validateMappingPath(title, "valuePath", mapping.getValuePath(), false);
        if (StringUtils.hasText(mapping.getChildrenPath())) {
            validateMappingPath(title, "childrenPath", mapping.getChildrenPath(), false);
        }
    }

    private static void validateMappingPath(String title, String name, String path, boolean allowRootArray) {
        if (!StringUtils.hasText(path)) {
            throw new BaseBusinessException("字段 \"" + title + "\" optionSource.mapping." + name + " 不能为空");
        }
        String trimmed = path.trim();
        if (allowRootArray && "$".equals(trimmed)) {
            return;
        }
        if (!trimmed.matches("^[a-zA-Z_][a-zA-Z0-9_]*(\\.[a-zA-Z_][a-zA-Z0-9_]*)*$")) {
            throw new BaseBusinessException("字段 \"" + title + "\" optionSource.mapping." + name + " 只支持简单点路径");
        }
    }

    private static void validateJsonObject(Map<?, ?> map, String label) {
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String key) || !StringUtils.hasText(key)) {
                throw new BaseBusinessException(label + " 参数名不能为空");
            }
            validateJsonValue(entry.getValue(), label + "." + key);
        }
    }

    private static void validateJsonValue(Object value, String label) {
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) {
            return;
        }
        if (value instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                validateJsonValue(list.get(i), label + "[" + i + "]");
            }
            return;
        }
        if (value instanceof Map<?, ?> map) {
            validateJsonObject(map, label);
            return;
        }
        throw new BaseBusinessException(label + " 只允许 JSON 基础类型、数组或对象");
    }

    private static void validateLinkageRules(List<DynamicFormLinkageRuleVO> rules,
                                             Map<String, DynamicFormFieldVO> fieldMap,
                                             FormFieldRegistry registry) {
        for (int i = 0; i < rules.size(); i++) {
            DynamicFormLinkageRuleVO rule = rules.get(i);
            int idx = i + 1;
            if (!StringUtils.hasText(rule.getTargetFieldId())) {
                throw new BaseBusinessException("联动规则 #" + idx + " 缺少目标字段");
            }
            if (rule.getActionType() == null) {
                throw new BaseBusinessException("联动规则 #" + idx + " 动作类型不能为空");
            }
            if (CollectionUtils.isEmpty(rule.getConditionTree())) {
                throw new BaseBusinessException("联动规则 #" + idx + " 缺少条件配置");
            }
            DynamicFormFieldVO targetField = fieldMap.get(rule.getTargetFieldId());
            if (targetField == null) {
                throw new BaseBusinessException("联动规则 #" + idx + " 的目标字段 \"" + rule.getTargetFieldId() + "\" 不存在");
            }
            validateConditionNode(rule.getConditionTree().getFirst(), idx, ".conditionTree[0]",
                    rule.getTargetFieldId(), fieldMap, registry);
            validateActionValue(rule, idx);
            validateActionCompatibility(rule, idx, targetField, registry);
        }
    }

    private static void validateConditionNode(DynamicFormLinkageNodeVO node,
                                              int ruleIdx,
                                              String path,
                                              String targetFieldId,
                                              Map<String, DynamicFormFieldVO> fieldMap,
                                              FormFieldRegistry registry) {
        if (node == null) {
            return;
        }
        String nodeType = node.getNodeType();
        if (FormConstants.NODE_TYPE_AND.equals(nodeType) || FormConstants.NODE_TYPE_OR.equals(nodeType)) {
            if (CollectionUtils.isEmpty(node.getChildren())) {
                throw new BaseBusinessException("联动规则 #" + ruleIdx + path + " 逻辑节点缺少子节点");
            }
            for (int i = 0; i < node.getChildren().size(); i++) {
                validateConditionNode(node.getChildren().get(i), ruleIdx, path + ".children[" + i + "]",
                        targetFieldId, fieldMap, registry);
            }
            return;
        }
        if (FormConstants.NODE_TYPE_CONDITION.equals(nodeType)) {
            String errorPrefix = "联动规则 #" + ruleIdx + path;
            if (!StringUtils.hasText(node.getTriggerFieldId())) {
                throw new BaseBusinessException(errorPrefix + " 缺少触发字段");
            }
            if (!StringUtils.hasText(node.getTriggerCondition())) {
                throw new BaseBusinessException(errorPrefix + " 缺少条件运算符");
            }
            FormFieldRegistry.FieldPath fieldPath = FormFieldRegistry.splitFieldPath(node.getTriggerFieldId());
            DynamicFormFieldVO triggerField = fieldMap.get(fieldPath.rootFieldId());
            if (triggerField == null) {
                throw new BaseBusinessException(errorPrefix + " 的触发字段 \"" + node.getTriggerFieldId() + "\" 不存在");
            }
            if (fieldPath.rootFieldId().equals(targetFieldId)) {
                throw new BaseBusinessException(errorPrefix + " 触发字段与目标字段相同");
            }
            AbstractFormFieldHandler<?, ?> triggerHandler = registry.getRequiredHandler(
                    triggerField.getType(), triggerField.getCustomType());
            if (!triggerHandler.supportsSubKey(triggerField, fieldPath.subKey())) {
                throw new BaseBusinessException(errorPrefix + " 不支持的触发字段子维度: " + node.getTriggerFieldId());
            }
            String op = node.getTriggerCondition().trim().toUpperCase(Locale.ROOT);
            Set<String> allowedOps = triggerHandler.supportedOperators(triggerField, fieldPath.subKey());
            if (!allowedOps.contains(op)) {
                throw new BaseBusinessException(errorPrefix + " 条件运算符无效: " + node.getTriggerCondition());
            }
            triggerHandler.validateConditionValue(triggerField, fieldPath.subKey(), op, node.getTriggerValue(), errorPrefix);
            return;
        }
        throw new BaseBusinessException("联动规则 #" + ruleIdx + path + " 节点类型无效: " + nodeType);
    }

    private static void validateActionValue(DynamicFormLinkageRuleVO rule, int idx) {
        DynamicFormLinkageActionType actionType = rule.getActionType();
        Object actionValue = rule.getActionValue();
        if (actionValue == null) {
            return;
        }
        switch (actionType) {
            case SET_PATTERN -> {
                String pattern = actionValue instanceof Map<?, ?> m
                        ? (m.get("pattern") == null ? null : String.valueOf(m.get("pattern")))
                        : String.valueOf(actionValue);
                if (StringUtils.hasText(pattern)) {
                    try {
                        Pattern.compile(pattern);
                    } catch (PatternSyntaxException ex) {
                        throw new BaseBusinessException("联动规则 #" + idx + " 正则表达式无效");
                    }
                }
            }
            case SET_SPAN -> {
                int span;
                Object rawSpan = actionValue instanceof Map<?, ?> m ? m.get("span") : actionValue;
                if (!(rawSpan instanceof Number n)) {
                    throw new BaseBusinessException("联动规则 #" + idx + " 的 span 必须是数字");
                }
                span = n.intValue();
                if (span < 1 || span > 24) {
                    throw new BaseBusinessException("联动规则 #" + idx + " 的 span 需在 1-24 之间");
                }
            }
            case REQUIRED, DISABLED -> {
                if (!(actionValue instanceof Boolean)) {
                    throw new BaseBusinessException("联动规则 #" + idx + " actionValue 必须是布尔值");
                }
            }
            default -> {
                // 其他动作参数不做强约束
            }
        }
    }

    private static void validateActionCompatibility(DynamicFormLinkageRuleVO rule,
                                                    int idx,
                                                    DynamicFormFieldVO targetField,
                                                    FormFieldRegistry registry) {
        AbstractFormFieldHandler<?, ?> handler = registry.getRequiredHandler(
                targetField.getType(), targetField.getCustomType());
        if (!handler.supportedLinkageActions().contains(rule.getActionType())) {
            String typeLabel = targetField.getType() == DynamicFormFieldType.CUSTOM
                    ? targetField.getType() + ":" + targetField.getCustomType()
                    : String.valueOf(targetField.getType());
            throw new BaseBusinessException(
                    "联动规则 #" + idx + " 动作 \"" + rule.getActionType()
                            + "\" 不支持目标字段类型 \"" + typeLabel + "\"");
        }
    }

}
