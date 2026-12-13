package com.cat.simple.form.support;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.constant.FormConstants;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.schema.DynamicFormOption;
import com.cat.simple.form.model.schema.DynamicFormTableColumn;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;

/**
 * 动态表单提交数据运行时校验器（无状态纯逻辑）。
 * <p>
 * 结合 {@link LinkageEngine} 计算联动状态（自动跳过被隐藏或禁用的字段，并应用联动必填/正则覆写），
 * 对 19 种字段类型的提交值执行类型、范围、选项与格式校验。
 */
public final class FormDataValidator {

    private FormDataValidator() {
    }

    /**
     * 校验提交的表单数据，并裁剪不属于当前表单版本的未知字段键
     */
    public static void validate(List<DynamicFormFieldDO> fields,
                                Map<String, Object> data,
                                List<DynamicFormLinkageRuleVO> rules) {
        Map<String, Object> safeData = data == null ? Collections.emptyMap() : data;
        Map<String, LinkageEngine.FieldEffect> effects = LinkageEngine.evalFieldEffects(rules, safeData);

        if (data != null) {
            Set<String> fieldIds = fields.stream()
                    .map(DynamicFormFieldDO::getFieldId)
                    .collect(Collectors.toSet());
            data.keySet().retainAll(fieldIds);
        }

        for (DynamicFormFieldDO field : fields) {
            Object value = safeData.get(field.getFieldId());
            LinkageEngine.FieldEffect effect = effects.get(field.getFieldId());
            if (effect != null && (!effect.visible() || effect.disabled())) {
                continue;
            }
            boolean required = effect != null && effect.requiredOverride() != null
                    ? effect.requiredOverride()
                    : FormConstants.REQUIRED_TRUE.equals(field.getRequired());

            validateFieldValue(field, value, required, effect);
        }
    }

    private static void validateFieldValue(DynamicFormFieldDO field, Object value,
                                           boolean required, LinkageEngine.FieldEffect effect) {
        String title = field.getTitle();
        switch (field.getType()) {
            case MULTISELECT, CHECKBOX -> {
                if (value != null && !(value instanceof List<?>)) {
                    throw new BaseBusinessException(title + " 值格式错误，应为数组");
                }
                List<?> arr = FormSchemaValidator.extractList(value);
                if (required && arr.isEmpty()) {
                    throw new BaseBusinessException(title + " 必填");
                }
                if (arr.isEmpty()) {
                    return;
                }
                validateSelectionBounds(title, arr.size(), field.getMin(), field.getMax());
                if (FormSchemaValidator.isApiOptionSource(field.getOptionSource())) {
                    FormSchemaValidator.validateApiOptionValueStructure(title, field.getType(), value, false);
                    return;
                }
                Set<String> optionValues = extractOptionValues(field.getOptions());
                for (Object item : arr) {
                    if (!optionValues.contains(String.valueOf(item))) {
                        throw new BaseBusinessException(title + " 包含无效选项值: " + item);
                    }
                }
            }
            case MULTICASCADER -> {
                if (value != null && !(value instanceof List<?>)) {
                    throw new BaseBusinessException(title + " 值格式错误，应为二维路径数组");
                }
                List<?> arr = FormSchemaValidator.extractList(value);
                if (required && arr.isEmpty()) {
                    throw new BaseBusinessException(title + " 必填");
                }
                if (arr.isEmpty()) {
                    return;
                }
                validateSelectionBounds(title, arr.size(), field.getMin(), field.getMax());
                if (FormSchemaValidator.isApiOptionSource(field.getOptionSource())) {
                    FormSchemaValidator.validateApiOptionValueStructure(title, field.getType(), value, false);
                    return;
                }
                for (Object item : arr) {
                    if (item instanceof List<?> path) {
                        FormSchemaValidator.validateCascaderPath(field.getOptions(), path, title);
                    } else {
                        throw new BaseBusinessException(title + " 值格式错误，每条选中项应为路径数组");
                    }
                }
            }
            case CASCADER -> {
                if (value != null && !(value instanceof List<?>)) {
                    throw new BaseBusinessException(title + " 值格式错误，应为路径数组");
                }
                List<?> path = FormSchemaValidator.extractList(value);
                if (required && path.isEmpty()) {
                    throw new BaseBusinessException(title + " 必填");
                }
                if (!path.isEmpty()) {
                    if (FormSchemaValidator.isApiOptionSource(field.getOptionSource())) {
                        FormSchemaValidator.validateApiOptionValueStructure(title, field.getType(), value, false);
                    } else {
                        FormSchemaValidator.validateCascaderPath(field.getOptions(), path, title);
                    }
                }
            }
            case DATERANGE -> {
                List<?> arr = FormSchemaValidator.extractList(value);
                if (required && arr.isEmpty()) {
                    throw new BaseBusinessException(title + " 必填");
                }
                if (!arr.isEmpty() && arr.size() != 2) {
                    throw new BaseBusinessException(title + " 日期区间必须包含开始和结束两个日期");
                }
            }
            case TABLE -> validateTableValue(field, value, required);
            case UPLOAD -> {
                List<?> arr = FormSchemaValidator.extractList(value);
                if (required && arr.isEmpty()) {
                    throw new BaseBusinessException(title + " 必填");
                }
                if (arr.isEmpty()) {
                    return;
                }
                if (field.getMinLength() != null && arr.size() < field.getMinLength()) {
                    throw new BaseBusinessException(title + " 至少上传 " + field.getMinLength() + " 个文件");
                }
                if (field.getMaxLength() != null && arr.size() > field.getMaxLength()) {
                    throw new BaseBusinessException(title + " 最多上传 " + field.getMaxLength() + " 个文件");
                }
            }
            default -> validateScalarValue(field, value, required, effect);
        }
    }

    private static void validateSelectionBounds(String title, int size, Integer min, Integer max) {
        if (min != null && size < min) {
            throw new BaseBusinessException(title + " 至少选择 " + min + " 项");
        }
        if (max != null && size > max) {
            throw new BaseBusinessException(title + " 最多选择 " + max + " 项");
        }
    }

    private static void validateTableValue(DynamicFormFieldDO field, Object value, boolean required) {
        String title = field.getTitle();
        if (value != null && !(value instanceof List<?>)) {
            throw new BaseBusinessException(title + " 值格式错误，应为行对象数组");
        }
        List<?> arr = FormSchemaValidator.extractList(value);
        if (required && arr.isEmpty()) {
            throw new BaseBusinessException(title + " 必填");
        }
        if (field.getMin() != null && arr.size() < field.getMin()) {
            throw new BaseBusinessException(title + " 至少需要 " + field.getMin() + " 行数据");
        }
        if (field.getMax() != null && arr.size() > field.getMax()) {
            throw new BaseBusinessException(title + " 最多允许 " + field.getMax() + " 行数据");
        }
        if (arr.isEmpty()) {
            return;
        }
        if (CollectionUtils.isEmpty(field.getColumns())) {
            throw new BaseBusinessException(title + " 缺少列定义");
        }
        Set<String> colKeys = new HashSet<>();
        for (DynamicFormTableColumn col : field.getColumns()) {
            if (col == null) {
                throw new BaseBusinessException(title + " 列定义不能为空");
            }
            colKeys.add(col.getKey());
        }
        for (Object row : arr) {
            if (!(row instanceof Map<?, ?> map)) {
                throw new BaseBusinessException(title + " 每行数据必须是对象");
            }
            for (Object key : map.keySet()) {
                if (!colKeys.contains(String.valueOf(key))) {
                    throw new BaseBusinessException(title + " 包含未定义的列: " + key);
                }
            }
        }
    }

    private static void validateScalarValue(DynamicFormFieldDO field, Object value,
                                            boolean required, LinkageEngine.FieldEffect effect) {
        String title = field.getTitle();
        String strVal = value == null ? null : value.toString();
        if (required && !StringUtils.hasText(strVal)) {
            throw new BaseBusinessException(title + " 必填");
        }
        if (!StringUtils.hasText(strVal)) {
            return;
        }
        if (FormSchemaValidator.isApiOptionSource(field.getOptionSource())) {
            FormSchemaValidator.validateApiOptionValueStructure(title, field.getType(), value, false);
        } else {
            validateScalarFormat(field, strVal);
        }
        if (field.getMinLength() != null && strVal.length() < field.getMinLength()) {
            throw new BaseBusinessException(title + " 长度不能小于 " + field.getMinLength());
        }
        if (field.getMaxLength() != null && strVal.length() > field.getMaxLength()) {
            throw new BaseBusinessException(title + " 长度不能大于 " + field.getMaxLength());
        }
        if (field.getType() == DynamicFormFieldType.NUMBER) {
            double num = FormSchemaValidator.parseNumberOrThrow(strVal, title + " 必须为数字");
            if (field.getMin() != null && num < field.getMin()) {
                throw new BaseBusinessException(title + " 不能小于 " + field.getMin());
            }
            if (field.getMax() != null && num > field.getMax()) {
                throw new BaseBusinessException(title + " 不能大于 " + field.getMax());
            }
        }

        String effectivePattern = effect != null && effect.pattern() != null ? effect.pattern() : field.getPattern();
        String effectivePatternTips = effect != null && effect.patternTips() != null ? effect.patternTips() : field.getPatternTips();
        if (StringUtils.hasText(effectivePattern)) {
            try {
                if (!Pattern.matches(effectivePattern, strVal)) {
                    throw new BaseBusinessException(
                            StringUtils.hasText(effectivePatternTips) ? effectivePatternTips : title + " 格式不正确");
                }
            } catch (PatternSyntaxException ex) {
                throw new BaseBusinessException(title + " 正则表达式配置错误");
            }
        }
    }

    private static void validateScalarFormat(DynamicFormFieldDO field, String strVal) {
        String title = field.getTitle();
        switch (field.getType()) {
            case SELECT, RADIO -> {
                if (!extractOptionValues(field.getOptions()).contains(strVal)) {
                    throw new BaseBusinessException(title + " 选项值无效: " + strVal);
                }
            }
            case SWITCH -> {
                String sv = strVal.trim().toLowerCase(Locale.ROOT);
                if (!"true".equals(sv) && !"false".equals(sv) && !"1".equals(sv) && !"0".equals(sv)) {
                    throw new BaseBusinessException(title + " 值必须是布尔类型");
                }
            }
            case RATE -> {
                double num = FormSchemaValidator.parseNumberOrThrow(strVal, title + " 评分值必须是数字");
                double max = field.getMax() != null ? field.getMax() : 5;
                if (num < 0 || num > max) {
                    throw new BaseBusinessException(title + " 评分值需在 0-" + max + " 之间");
                }
            }
            case SLIDER -> {
                double num = FormSchemaValidator.parseNumberOrThrow(strVal, title + " 滑块值必须是数字");
                if ((field.getMin() != null && num < field.getMin())
                        || (field.getMax() != null && num > field.getMax())) {
                    throw new BaseBusinessException(title + " 滑块值需在 " + field.getMin() + "-" + field.getMax() + " 之间");
                }
            }
            case COLOR -> {
                if (!strVal.matches("^#[0-9A-Fa-f]{6}$")) {
                    throw new BaseBusinessException(title + " 颜色格式不正确，应为 #RRGGBB");
                }
            }
            default -> {
                // 其他标量类型由长度/数字/正则统一校验
            }
        }
    }

    private static Set<String> extractOptionValues(List<DynamicFormOption> options) {
        if (CollectionUtils.isEmpty(options)) {
            return Collections.emptySet();
        }
        return options.stream().map(DynamicFormOption::getValue).collect(Collectors.toSet());
    }

}
