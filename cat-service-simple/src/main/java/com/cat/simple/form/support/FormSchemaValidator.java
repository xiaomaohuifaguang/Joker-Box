package com.cat.simple.form.support;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.constant.FormConstants;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.model.schema.DynamicFormOption;
import com.cat.simple.form.model.schema.DynamicFormOptionMapping;
import com.cat.simple.form.model.schema.DynamicFormOptionSource;
import com.cat.simple.form.model.schema.DynamicFormTableColumn;
import com.cat.simple.form.model.vo.DynamicFormFieldGroupVO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageNodeVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;
import com.cat.simple.form.model.vo.DynamicFormVO;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;

/**
 * 动态表单草稿与发布前 Schema 全量校验器（无状态纯逻辑）。
 * <p>
 * 覆盖表单基础信息、分组结构、19 种字段类型配置、同源 API 选项数据源（防 SSRF）、
 * 字段唯一性、联动规则条件树合法性及动作类型兼容性校验。
 */
public final class FormSchemaValidator {

    static final Set<DynamicFormFieldType> OPTION_SOURCE_FIELD_TYPES = EnumSet.of(
            DynamicFormFieldType.SELECT,
            DynamicFormFieldType.MULTISELECT,
            DynamicFormFieldType.RADIO,
            DynamicFormFieldType.CHECKBOX,
            DynamicFormFieldType.CASCADER,
            DynamicFormFieldType.MULTICASCADER
    );

    private static final Set<String> VALID_CONDITIONS = Set.of(
            "EQ", "NE", "GT", "LT", "GE", "LE", "IN", "NOT_IN", "EMPTY", "NOT_EMPTY", "REGEX"
    );

    private static final Set<String> NUMERIC_CONDITIONS = Set.of("GT", "LT", "GE", "LE");
    private static final Set<String> COLLECTION_CONDITIONS = Set.of("IN", "NOT_IN");

    private static final Set<DynamicFormLinkageActionType> COMMON_ACTIONS = EnumSet.of(
            DynamicFormLinkageActionType.SHOW,
            DynamicFormLinkageActionType.HIDE,
            DynamicFormLinkageActionType.REQUIRED,
            DynamicFormLinkageActionType.DISABLED,
            DynamicFormLinkageActionType.ENABLED,
            DynamicFormLinkageActionType.SET_SPAN
    );

    private FormSchemaValidator() {
    }

    /**
     * 草稿保存时的轻量级字段校验（保证 fieldId 全局不重复、标题非空与区间上下限合理）
     */
    public static void validateDraftFields(List<DynamicFormFieldVO> allFields) {
        if (CollectionUtils.isEmpty(allFields)) {
            return;
        }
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
        }
    }

    /**
     * 发布前 7 步全量校验
     */
    public static void validateBeforeDeploy(DynamicFormVO form) {
        if (form == null) {
            throw new BaseBusinessException("表单定义不能为空");
        }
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
        for (DynamicFormFieldVO field : allFields) {
            validateField(field);
        }

        Set<String> fieldIds = allFields.stream()
                .map(DynamicFormFieldVO::getFieldId)
                .collect(Collectors.toSet());
        Map<String, DynamicFormFieldType> fieldIdToType = allFields.stream()
                .collect(Collectors.toMap(DynamicFormFieldVO::getFieldId, DynamicFormFieldVO::getType));

        List<DynamicFormLinkageRuleVO> rules = form.getLinkageRules();
        if (!CollectionUtils.isEmpty(rules)) {
            validateLinkageRules(rules);
            validateLinkageFieldConsistency(rules, fieldIds);
            validateActionCompatibility(rules, fieldIdToType);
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

    private static void validateField(DynamicFormFieldVO field) {
        String title = field.getTitle();
        String fieldId = field.getFieldId();
        DynamicFormFieldType type = field.getType();
        String defaultValueStr = field.getDefaultValue() == null ? null : field.getDefaultValue().toString();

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

        validateOptionSource(field.getTitle(), field.getType(), field.getOptionSource());

        switch (type) {
            case INPUT -> validateLengthRange(title, field.getMinLength(), field.getMaxLength());
            case NUMBER -> {
                if (field.getMin() != null && field.getMax() != null && field.getMax() < field.getMin()) {
                    throw new BaseBusinessException("字段 \"" + title + "\" 最大值不能小于最小值");
                }
                if (StringUtils.hasText(defaultValueStr)) {
                    parseNumberOrThrow(defaultValueStr, "字段 \"" + title + "\" 默认值必须是数字");
                }
            }
            case SELECT, RADIO -> {
                if (isApiOptionSource(field.getOptionSource())) {
                    validateApiOptionValueStructure(title, type, field.getDefaultValue(), true);
                    break;
                }
                if (CollectionUtils.isEmpty(field.getOptions())) {
                    throw new BaseBusinessException("字段 \"" + title + "\" 缺少选项");
                }
                validateOptions(field.getOptions(), title);
                if (StringUtils.hasText(defaultValueStr)) {
                    boolean match = field.getOptions().stream()
                            .anyMatch(o -> defaultValueStr.equals(o.getValue()));
                    if (!match) {
                        throw new BaseBusinessException("字段 \"" + title + "\" 默认值不在选项列表中");
                    }
                }
            }
            case MULTISELECT, CHECKBOX -> {
                if (isApiOptionSource(field.getOptionSource())) {
                    validateApiOptionValueStructure(title, type, field.getDefaultValue(), true);
                } else {
                    if (CollectionUtils.isEmpty(field.getOptions())) {
                        throw new BaseBusinessException("字段 \"" + title + "\" 缺少选项");
                    }
                    validateOptions(field.getOptions(), title);
                }
                validateCountRange(title, field.getMin(), field.getMax(), "勾选数");
            }
            case CASCADER -> {
                if (isApiOptionSource(field.getOptionSource())) {
                    validateApiOptionValueStructure(title, type, field.getDefaultValue(), true);
                } else {
                    if (CollectionUtils.isEmpty(field.getOptions())) {
                        throw new BaseBusinessException("字段 \"" + title + "\" 缺少选项");
                    }
                    validateCascaderOptions(field.getOptions(), title, 0);
                    if (field.getDefaultValue() != null) {
                        validateCascaderPath(field.getOptions(), extractList(field.getDefaultValue()), title);
                    }
                }
                validateCascaderProps(title, field.getProps());
            }
            case MULTICASCADER -> {
                if (isApiOptionSource(field.getOptionSource())) {
                    validateApiOptionValueStructure(title, type, field.getDefaultValue(), true);
                } else {
                    if (CollectionUtils.isEmpty(field.getOptions())) {
                        throw new BaseBusinessException("字段 \"" + title + "\" 缺少选项");
                    }
                    validateCascaderOptions(field.getOptions(), title, 0);
                    if (field.getDefaultValue() != null) {
                        for (Object item : extractList(field.getDefaultValue())) {
                            if (item instanceof List<?> path) {
                                validateCascaderPath(field.getOptions(), path, title);
                            } else {
                                throw new BaseBusinessException("字段 \"" + title + "\" 默认值格式错误，应为路径数组的数组");
                            }
                        }
                    }
                }
                validateCascaderProps(title, field.getProps());
            }
            case DATERANGE -> {
                if (field.getDefaultValue() != null) {
                    List<?> arr = extractList(field.getDefaultValue());
                    if (arr.size() != 2) {
                        throw new BaseBusinessException("字段 \"" + title + "\" 默认值必须是包含两个日期的数组");
                    }
                    for (Object item : arr) {
                        if (item == null || !StringUtils.hasText(String.valueOf(item))) {
                            throw new BaseBusinessException("字段 \"" + title + "\" 默认日期值不能为空");
                        }
                    }
                }
            }
            case SWITCH -> {
                if (StringUtils.hasText(defaultValueStr)) {
                    String dv = defaultValueStr.trim().toLowerCase(Locale.ROOT);
                    if (!"true".equals(dv) && !"false".equals(dv) && !"1".equals(dv) && !"0".equals(dv)) {
                        throw new BaseBusinessException("字段 \"" + title + "\" 默认值必须是布尔值");
                    }
                }
            }
            case TEXTAREA -> {
                validateLengthRange(title, field.getMinLength(), field.getMaxLength());
                if (field.getMin() != null && field.getMin() < 1) {
                    throw new BaseBusinessException("字段 \"" + title + "\" 最小行数不能小于1");
                }
                if (field.getMin() != null && field.getMax() != null && field.getMax() < field.getMin()) {
                    throw new BaseBusinessException("字段 \"" + title + "\" 最大行数不能小于最小行数");
                }
            }
            case TABLE -> validateTableField(title, field);
            case UPLOAD -> {
                if (field.getMaxLength() != null && field.getMaxLength() < 1) {
                    throw new BaseBusinessException("字段 \"" + title + "\" 最多上传数量不能小于1");
                }
            }
            case RATE -> {
                if (field.getMax() != null && field.getMax() < 1) {
                    throw new BaseBusinessException("字段 \"" + title + "\" 最大分值不能小于1");
                }
                if (StringUtils.hasText(defaultValueStr)) {
                    double val = parseNumberOrThrow(defaultValueStr, "字段 \"" + title + "\" 默认值必须是数字");
                    if (val < 0 || (field.getMax() != null && val > field.getMax())) {
                        throw new BaseBusinessException("字段 \"" + title + "\" 默认值超出评分范围");
                    }
                }
            }
            case SLIDER -> {
                if (field.getMax() != null && field.getMin() != null && field.getMax() <= field.getMin()) {
                    throw new BaseBusinessException("字段 \"" + title + "\" 最大值必须大于最小值");
                }
                if (StringUtils.hasText(defaultValueStr)) {
                    double val = parseNumberOrThrow(defaultValueStr, "字段 \"" + title + "\" 默认值必须是数字");
                    if ((field.getMin() != null && val < field.getMin())
                            || (field.getMax() != null && val > field.getMax())) {
                        throw new BaseBusinessException("字段 \"" + title + "\" 默认值超出滑块范围");
                    }
                }
            }
            case DATE, DATETIME, TIME, COLOR -> {
                // 字符串日期/时间/颜色，发布阶段不做严格格式校验
            }
        }
    }

    private static void validateLengthRange(String title, Integer minLength, Integer maxLength) {
        if (minLength != null && minLength < 0) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最小长度不能为负数");
        }
        if (maxLength != null && maxLength < 1) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最大长度不能小于1");
        }
        if (minLength != null && maxLength != null && maxLength < minLength) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最大长度不能小于最小长度");
        }
    }

    private static void validateCountRange(String title, Integer min, Integer max, String unit) {
        if (min != null && min < 0) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最少" + unit + "不能为负数");
        }
        if (max != null && max < 1) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最多" + unit + "不能小于1");
        }
        if (min != null && max != null && max < min) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最多" + unit + "不能小于最少" + unit);
        }
    }

    private static void validateTableField(String title, DynamicFormFieldVO field) {
        if (CollectionUtils.isEmpty(field.getColumns())) {
            throw new BaseBusinessException("字段 \"" + title + "\" 缺少列定义");
        }
        Set<String> colKeys = new HashSet<>();
        for (DynamicFormTableColumn col : field.getColumns()) {
            if (col == null) {
                throw new BaseBusinessException("字段 \"" + title + "\" 列定义不能为空");
            }
            if (!StringUtils.hasText(col.getKey())) {
                throw new BaseBusinessException("字段 \"" + title + "\" 列标识不能为空");
            }
            if (!col.getKey().matches("^[a-zA-Z][a-zA-Z0-9_]{0,31}$")) {
                throw new BaseBusinessException("字段 \"" + title + "\" 列标识格式错误：以字母开头，仅含字母数字下划线，最长32字符");
            }
            if (!colKeys.add(col.getKey())) {
                throw new BaseBusinessException("字段 \"" + title + "\" 列标识重复: " + col.getKey());
            }
            if (!StringUtils.hasText(col.getTitle())) {
                throw new BaseBusinessException("字段 \"" + title + "\" 列标题不能为空");
            }
            if (col.getTitle().trim().length() > 32) {
                throw new BaseBusinessException("字段 \"" + title + "\" 列标题长度不能超过32字符");
            }
        }
        validateCountRange(title, field.getMin(), field.getMax(), "行数");
        if (field.getDefaultValue() != null) {
            if (!(field.getDefaultValue() instanceof List<?> rows)) {
                throw new BaseBusinessException("字段 \"" + title + "\" 默认值格式错误，应为行对象数组");
            }
            for (Object row : rows) {
                if (!(row instanceof Map<?, ?> map)) {
                    throw new BaseBusinessException("字段 \"" + title + "\" 默认值每行必须是对象");
                }
                for (Object key : map.keySet()) {
                    if (!colKeys.contains(String.valueOf(key))) {
                        throw new BaseBusinessException("字段 \"" + title + "\" 默认值包含未定义的列: " + key);
                    }
                }
            }
        }
    }

    private static void validateCascaderProps(String title, Object propsObj) {
        if (propsObj instanceof Map<?, ?> props) {
            Object checkStrictly = props.get("checkStrictly");
            if (checkStrictly != null && !(checkStrictly instanceof Boolean)) {
                throw new BaseBusinessException("字段 \"" + title + "\" props.checkStrictly 必须是 boolean");
            }
        }
    }

    private static void validateOptionSource(String title, DynamicFormFieldType type, DynamicFormOptionSource source) {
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
        if (!OPTION_SOURCE_FIELD_TYPES.contains(type)) {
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

    private static void validateOptions(List<DynamicFormOption> options, String fieldTitle) {
        Set<String> values = new HashSet<>();
        for (DynamicFormOption opt : options) {
            if (!StringUtils.hasText(opt.getLabel())) {
                throw new BaseBusinessException("字段 \"" + fieldTitle + "\" 选项标签不能为空");
            }
            if (opt.getLabel().length() > 64) {
                throw new BaseBusinessException("字段 \"" + fieldTitle + "\" 选项标签长度不能超过64字符");
            }
            if (!StringUtils.hasText(opt.getValue())) {
                throw new BaseBusinessException("字段 \"" + fieldTitle + "\" 选项值不能为空");
            }
            if (!values.add(opt.getValue())) {
                throw new BaseBusinessException("字段 \"" + fieldTitle + "\" 选项值重复: " + opt.getValue());
            }
        }
    }

    private static void validateCascaderOptions(List<DynamicFormOption> options, String fieldTitle, int depth) {
        if (depth > 10) {
            throw new BaseBusinessException("级联选项嵌套层级不能超过10层");
        }
        for (DynamicFormOption opt : options) {
            if (!StringUtils.hasText(opt.getLabel())) {
                throw new BaseBusinessException("字段 \"" + fieldTitle + "\" 选项标签不能为空");
            }
            if (!StringUtils.hasText(opt.getValue())) {
                throw new BaseBusinessException("字段 \"" + fieldTitle + "\" 选项值不能为空");
            }
            if (!CollectionUtils.isEmpty(opt.getChildren())) {
                validateCascaderOptions(opt.getChildren(), fieldTitle, depth + 1);
            }
        }
    }

    private static void validateLinkageRules(List<DynamicFormLinkageRuleVO> rules) {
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
            validateConditionNode(rule.getConditionTree().getFirst(), idx, ".conditionTree[0]");
            validateActionValue(rule, idx);
        }
    }

    private static void validateConditionNode(DynamicFormLinkageNodeVO node, int ruleIdx, String path) {
        if (node == null) {
            return;
        }
        String nodeType = node.getNodeType();
        if (FormConstants.NODE_TYPE_AND.equals(nodeType) || FormConstants.NODE_TYPE_OR.equals(nodeType)) {
            if (CollectionUtils.isEmpty(node.getChildren())) {
                throw new BaseBusinessException("联动规则 #" + ruleIdx + path + " 逻辑节点缺少子节点");
            }
            for (int i = 0; i < node.getChildren().size(); i++) {
                validateConditionNode(node.getChildren().get(i), ruleIdx, path + ".children[" + i + "]");
            }
            return;
        }
        if (FormConstants.NODE_TYPE_CONDITION.equals(nodeType)) {
            if (!StringUtils.hasText(node.getTriggerFieldId())) {
                throw new BaseBusinessException("联动规则 #" + ruleIdx + path + " 缺少触发字段");
            }
            if (!StringUtils.hasText(node.getTriggerCondition())) {
                throw new BaseBusinessException("联动规则 #" + ruleIdx + path + " 缺少条件运算符");
            }
            if (!VALID_CONDITIONS.contains(node.getTriggerCondition())) {
                throw new BaseBusinessException("联动规则 #" + ruleIdx + path + " 条件运算符无效: " + node.getTriggerCondition());
            }
            if ("REGEX".equals(node.getTriggerCondition())) {
                if (node.getTriggerValue() == null) {
                    throw new BaseBusinessException("联动规则 #" + ruleIdx + path + " REGEX 条件缺少触发值");
                }
                try {
                    Pattern.compile(String.valueOf(node.getTriggerValue()));
                } catch (PatternSyntaxException ex) {
                    throw new BaseBusinessException("联动规则 #" + ruleIdx + path + " 正则表达式无效");
                }
            }
            if (NUMERIC_CONDITIONS.contains(node.getTriggerCondition()) && node.getTriggerValue() != null) {
                parseNumberOrThrow(String.valueOf(node.getTriggerValue()),
                        "联动规则 #" + ruleIdx + path + " 触发值必须是数字");
            }
            if (COLLECTION_CONDITIONS.contains(node.getTriggerCondition())) {
                if (node.getTriggerValue() == null) {
                    throw new BaseBusinessException("联动规则 #" + ruleIdx + path + " 触发值不能为空");
                }
                if (node.getTriggerValue() instanceof Collection<?> c && c.isEmpty()) {
                    throw new BaseBusinessException("联动规则 #" + ruleIdx + path + " 触发值数组不能为空");
                }
            }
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

    private static void validateLinkageFieldConsistency(List<DynamicFormLinkageRuleVO> rules, Set<String> fieldIds) {
        for (int i = 0; i < rules.size(); i++) {
            DynamicFormLinkageRuleVO rule = rules.get(i);
            int idx = i + 1;
            if (!fieldIds.contains(rule.getTargetFieldId())) {
                throw new BaseBusinessException("联动规则 #" + idx + " 的目标字段 \"" + rule.getTargetFieldId() + "\" 不存在");
            }
            if (!CollectionUtils.isEmpty(rule.getConditionTree())) {
                validateTriggerField(rule.getConditionTree().getFirst(), idx,
                        ".conditionTree[0]", fieldIds, rule.getTargetFieldId());
            }
        }
    }

    private static void validateTriggerField(DynamicFormLinkageNodeVO node, int ruleIdx, String path,
                                             Set<String> fieldIds, String targetFieldId) {
        if (node == null) {
            return;
        }
        if (FormConstants.NODE_TYPE_CONDITION.equals(node.getNodeType())) {
            String triggerId = node.getTriggerFieldId();
            if (StringUtils.hasText(triggerId)) {
                if (!fieldIds.contains(triggerId)) {
                    throw new BaseBusinessException(
                            "联动规则 #" + ruleIdx + path + " 的触发字段 \"" + triggerId + "\" 不存在");
                }
                if (triggerId.equals(targetFieldId)) {
                    throw new BaseBusinessException(
                            "联动规则 #" + ruleIdx + path + " 触发字段与目标字段相同");
                }
            }
            return;
        }
        if (!CollectionUtils.isEmpty(node.getChildren())) {
            for (int i = 0; i < node.getChildren().size(); i++) {
                validateTriggerField(node.getChildren().get(i), ruleIdx,
                        path + ".children[" + i + "]", fieldIds, targetFieldId);
            }
        }
    }

    private static void validateActionCompatibility(List<DynamicFormLinkageRuleVO> rules,
                                                    Map<String, DynamicFormFieldType> fieldIdToType) {
        for (int i = 0; i < rules.size(); i++) {
            DynamicFormLinkageRuleVO rule = rules.get(i);
            int idx = i + 1;
            DynamicFormFieldType fieldType = fieldIdToType.get(rule.getTargetFieldId());
            if (fieldType == null) {
                continue;
            }
            Set<DynamicFormLinkageActionType> validActions = EnumSet.copyOf(COMMON_ACTIONS);
            if (fieldType != DynamicFormFieldType.UPLOAD && fieldType != DynamicFormFieldType.TABLE) {
                validActions.add(DynamicFormLinkageActionType.VALUE);
            }
            if (fieldType == DynamicFormFieldType.INPUT || fieldType == DynamicFormFieldType.TEXTAREA) {
                validActions.add(DynamicFormLinkageActionType.SET_PATTERN);
            } else if (OPTION_SOURCE_FIELD_TYPES.contains(fieldType)) {
                validActions.add(DynamicFormLinkageActionType.OPTION);
            }
            if (!validActions.contains(rule.getActionType())) {
                throw new BaseBusinessException(
                        "联动规则 #" + idx + " 动作 \"" + rule.getActionType()
                                + "\" 不支持目标字段类型 \"" + fieldType + "\"");
            }
        }
    }

    // ---------- 同包共享给 FormDataValidator 复用的工具方法 ----------

    static boolean isApiOptionSource(DynamicFormOptionSource source) {
        return source != null && FormConstants.OPTION_SOURCE_API.equalsIgnoreCase(source.getType());
    }

    static List<?> extractList(Object value) {
        return value instanceof List<?> list ? list : Collections.emptyList();
    }

    static void validateCascaderPath(List<DynamicFormOption> options, List<?> path, String title) {
        if (CollectionUtils.isEmpty(path)) {
            throw new BaseBusinessException(title + " 级联选中路径不能为空");
        }
        List<DynamicFormOption> currentLevel = options;
        for (Object node : path) {
            String nodeValue = String.valueOf(node);
            boolean found = false;
            if (!CollectionUtils.isEmpty(currentLevel)) {
                for (DynamicFormOption opt : currentLevel) {
                    if (nodeValue.equals(opt.getValue())) {
                        found = true;
                        currentLevel = opt.getChildren();
                        break;
                    }
                }
            }
            if (!found) {
                throw new BaseBusinessException(title + " 级联路径中存在无效节点: " + nodeValue);
            }
        }
    }

    static void validateApiOptionValueStructure(String title, DynamicFormFieldType type,
                                                Object value, boolean defaultValue) {
        if (value == null) {
            return;
        }
        String label = defaultValue ? "默认值" : "值";
        switch (type) {
            case SELECT, RADIO -> {
                if (!isScalarOptionValue(value)) {
                    throw new BaseBusinessException("字段 \"" + title + "\" " + label + "必须是单值");
                }
            }
            case MULTISELECT, CHECKBOX -> {
                if (!(value instanceof List<?> list)) {
                    throw new BaseBusinessException("字段 \"" + title + "\" " + label + "必须是数组");
                }
                for (Object item : list) {
                    if (!isScalarOptionValue(item)) {
                        throw new BaseBusinessException("字段 \"" + title + "\" " + label + "数组项必须是单值");
                    }
                }
            }
            case CASCADER -> {
                if (!(value instanceof List<?> path)) {
                    throw new BaseBusinessException("字段 \"" + title + "\" " + label + "必须是一维路径数组");
                }
                validateApiCascaderPathStructure(title, path, label);
            }
            case MULTICASCADER -> {
                if (!(value instanceof List<?> paths)) {
                    throw new BaseBusinessException("字段 \"" + title + "\" " + label + "必须是二维路径数组");
                }
                for (Object item : paths) {
                    if (item instanceof List<?> path) {
                        validateApiCascaderPathStructure(title, path, label);
                    } else {
                        throw new BaseBusinessException("字段 \"" + title + "\" " + label + "必须是二维路径数组");
                    }
                }
            }
            default -> {
                // 非选项类字段不涉及远程数据源校验
            }
        }
    }

    private static void validateApiCascaderPathStructure(String title, List<?> path, String label) {
        if (path.isEmpty()) {
            throw new BaseBusinessException("字段 \"" + title + "\" " + label + "路径不能为空");
        }
        for (Object node : path) {
            if (!isScalarOptionValue(node)) {
                throw new BaseBusinessException("字段 \"" + title + "\" " + label + "路径节点必须是单值");
            }
        }
    }

    private static boolean isScalarOptionValue(Object value) {
        return value instanceof String || value instanceof Number;
    }

    static double parseNumberOrThrow(String str, String errorMsg) {
        try {
            return Double.parseDouble(str);
        } catch (NumberFormatException ex) {
            throw new BaseBusinessException(errorMsg);
        }
    }

}
