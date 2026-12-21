package com.cat.simple.form.field.basic;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.constant.FormConstants;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.schema.DynamicFormOption;
import com.cat.simple.form.model.schema.DynamicFormOptionSource;
import com.cat.simple.form.support.LinkageEngine;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;

/**
 * 19 种基础字段处理器共享校验工具（保持与历史校验规则 100% 等价）
 */
public final class BasicFieldValidationSupport {

    public static final List<DynamicFormLinkageActionType> TEXT_LINKAGE_ACTIONS = List.of(
            DynamicFormLinkageActionType.SHOW,
            DynamicFormLinkageActionType.HIDE,
            DynamicFormLinkageActionType.REQUIRED,
            DynamicFormLinkageActionType.DISABLED,
            DynamicFormLinkageActionType.ENABLED,
            DynamicFormLinkageActionType.SET_SPAN,
            DynamicFormLinkageActionType.VALUE,
            DynamicFormLinkageActionType.SET_PATTERN
    );

    public static final List<DynamicFormLinkageActionType> OPTION_LINKAGE_ACTIONS = List.of(
            DynamicFormLinkageActionType.SHOW,
            DynamicFormLinkageActionType.HIDE,
            DynamicFormLinkageActionType.REQUIRED,
            DynamicFormLinkageActionType.DISABLED,
            DynamicFormLinkageActionType.ENABLED,
            DynamicFormLinkageActionType.SET_SPAN,
            DynamicFormLinkageActionType.VALUE,
            DynamicFormLinkageActionType.OPTION
    );

    private static final DateTimeFormatter STRICT_DATE_FORMATTER =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

    private static final List<DateTimeFormatter> STRICT_DATETIME_FORMATTERS = List.of(
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm").withResolverStyle(ResolverStyle.STRICT)
    );

    private static final List<DateTimeFormatter> STRICT_TIME_FORMATTERS = List.of(
            DateTimeFormatter.ofPattern("HH:mm:ss").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT)
    );

    private BasicFieldValidationSupport() {
    }

    /**
     * 严格解析十进制数值（基于 {@link BigDecimal}，彻底拦截 NaN / Infinity 与非法数字文本）
     */
    public static BigDecimal parseStrictDecimal(String raw, String errorMsg) {
        if (!StringUtils.hasText(raw)) {
            throw new BaseBusinessException(errorMsg);
        }
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException ex) {
            throw new BaseBusinessException(errorMsg);
        }
    }

    /**
     * 严格解析日历日期 {@code yyyy-MM-dd}（拦截 2026-02-30 等非法日期）
     */
    public static LocalDate parseStrictDate(String raw, String errorMsg) {
        if (!StringUtils.hasText(raw)) {
            throw new BaseBusinessException(errorMsg);
        }
        try {
            return LocalDate.parse(raw.trim(), STRICT_DATE_FORMATTER);
        } catch (DateTimeParseException ex) {
            throw new BaseBusinessException(errorMsg);
        }
    }

    /**
     * 严格解析日期时间（兼容空格/T 分隔及是否带秒的 4 种标准格式）
     */
    public static LocalDateTime parseStrictDateTime(String raw, String errorMsg) {
        if (!StringUtils.hasText(raw)) {
            throw new BaseBusinessException(errorMsg);
        }
        String trimmed = raw.trim();
        for (DateTimeFormatter formatter : STRICT_DATETIME_FORMATTERS) {
            try {
                return LocalDateTime.parse(trimmed, formatter);
            } catch (DateTimeParseException ignored) {
                // 尝试下一种兼容格式
            }
        }
        throw new BaseBusinessException(errorMsg);
    }

    /**
     * 严格解析 24 小时制时间（兼容 {@code HH:mm:ss} 与 {@code HH:mm}）
     */
    public static LocalTime parseStrictTime(String raw, String errorMsg) {
        if (!StringUtils.hasText(raw)) {
            throw new BaseBusinessException(errorMsg);
        }
        String trimmed = raw.trim();
        for (DateTimeFormatter formatter : STRICT_TIME_FORMATTERS) {
            try {
                return LocalTime.parse(trimmed, formatter);
            } catch (DateTimeParseException ignored) {
                // 尝试下一种兼容格式
            }
        }
        throw new BaseBusinessException(errorMsg);
    }

    /**
     * 解析并校验 {@code DATERANGE} 的 {@code props.withTime} 布尔属性
     */
    public static boolean resolveDateRangeWithTime(String title, Object propsObj) {
        if (propsObj instanceof Map<?, ?> props && props.containsKey("withTime") && props.get("withTime") != null) {
            Object raw = props.get("withTime");
            if (raw instanceof Boolean b) {
                return b;
            }
            throw new BaseBusinessException("字段 \"" + title + "\" props.withTime 必须是 boolean");
        }
        return false;
    }

    /**
     * 校验日期区间格式与起止顺序（同时用于发布前默认值与运行时提交值校验）
     */
    public static void validateDateRangeItems(String title, Object propsObj, List<?> arr, boolean defaultValue) {
        boolean withTime = resolveDateRangeWithTime(title, propsObj);
        String prefix = defaultValue ? "字段 \"" + title + "\" 默认" : title + " ";
        if (arr.size() != 2) {
            throw new BaseBusinessException(defaultValue
                    ? "字段 \"" + title + "\" 默认值必须是包含两个日期的数组"
                    : title + " 日期区间必须包含开始和结束两个日期");
        }
        Object rawStart = arr.get(0);
        Object rawEnd = arr.get(1);
        if (rawStart == null || !StringUtils.hasText(String.valueOf(rawStart))
                || rawEnd == null || !StringUtils.hasText(String.valueOf(rawEnd))) {
            throw new BaseBusinessException(defaultValue
                    ? "字段 \"" + title + "\" 默认日期值不能为空"
                    : title + " 日期区间起止值不能为空");
        }
        String startStr = String.valueOf(rawStart).trim();
        String endStr = String.valueOf(rawEnd).trim();
        if (withTime) {
            LocalDateTime start = parseStrictDateTime(startStr, prefix + "开始日期时间格式不正确");
            LocalDateTime end = parseStrictDateTime(endStr, prefix + "结束日期时间格式不正确");
            if (end.isBefore(start)) {
                throw new BaseBusinessException(prefix + "结束日期时间不能早于开始日期时间");
            }
        } else {
            LocalDate start = parseStrictDate(startStr, prefix + "开始日期格式不正确，应为 yyyy-MM-dd");
            LocalDate end = parseStrictDate(endStr, prefix + "结束日期格式不正确，应为 yyyy-MM-dd");
            if (end.isBefore(start)) {
                throw new BaseBusinessException(prefix + "结束日期不能早于开始日期");
            }
        }
    }

    public static boolean isApiOptionSource(DynamicFormOptionSource source) {
        return source != null && FormConstants.OPTION_SOURCE_API.equalsIgnoreCase(source.getType());
    }

    public static Set<String> extractOptionValues(List<DynamicFormOption> options) {
        if (CollectionUtils.isEmpty(options)) {
            return Collections.emptySet();
        }
        return options.stream().map(DynamicFormOption::getValue).collect(Collectors.toSet());
    }

    public static void validateOptions(List<DynamicFormOption> options, String fieldTitle) {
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

    public static void validateCascaderOptions(List<DynamicFormOption> options, String fieldTitle, int depth) {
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

    public static void validateCascaderPath(List<DynamicFormOption> options, List<?> path, String title) {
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

    public static void validateCascaderProps(String title, Object propsObj) {
        if (propsObj instanceof Map<?, ?> props) {
            Object checkStrictly = props.get("checkStrictly");
            if (checkStrictly != null && !(checkStrictly instanceof Boolean)) {
                throw new BaseBusinessException("字段 \"" + title + "\" props.checkStrictly 必须是 boolean");
            }
        }
    }

    public static void validateApiOptionValueStructure(String title, DynamicFormFieldType type,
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

    public static void validateSelectionBounds(String title, int size, Integer min, Integer max) {
        if (min != null && size < min) {
            throw new BaseBusinessException(title + " 至少选择 " + min + " 项");
        }
        if (max != null && size > max) {
            throw new BaseBusinessException(title + " 最多选择 " + max + " 项");
        }
    }

    /**
     * 标量基础字段通用校验（必填 + 长度 + 联动正则覆写）
     *
     * @return 若值为空且非必填返回 {@code null}，否则返回非空字符串值供子类继续执行格式校验
     */
    public static String validateScalarCommonBeforeFormat(DynamicFormFieldDO field, Object value,
                                                          FieldValidationContext ctx) {
        String title = field.getTitle();
        String strVal = value == null ? null : value.toString();
        if (ctx.required() && !StringUtils.hasText(strVal)) {
            throw new BaseBusinessException(title + " 必填");
        }
        if (!StringUtils.hasText(strVal)) {
            return null;
        }
        return strVal;
    }

    public static void validateScalarLengthAndPattern(DynamicFormFieldDO field, String strVal,
                                                      FieldValidationContext ctx) {
        String title = field.getTitle();
        if (field.getMinLength() != null && strVal.length() < field.getMinLength()) {
            throw new BaseBusinessException(title + " 长度不能小于 " + field.getMinLength());
        }
        if (field.getMaxLength() != null && strVal.length() > field.getMaxLength()) {
            throw new BaseBusinessException(title + " 长度不能大于 " + field.getMaxLength());
        }
        LinkageEngine.FieldEffect effect = ctx.effect();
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

}
