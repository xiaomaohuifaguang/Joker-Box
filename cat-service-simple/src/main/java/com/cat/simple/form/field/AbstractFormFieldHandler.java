package com.cat.simple.form.field;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.model.ComparableDimension;
import com.cat.simple.form.field.model.FieldDefaultValueContext;
import com.cat.simple.form.field.model.FieldTypeDescriptor;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 动态表单字段类型处理器抽象总基类
 * <p>
 * 仓库内所有基础字段（19 种）与自定义组件字段（{@code type = CUSTOM}）均继承本基类，
 * 统一收口元数据自描述、特殊配置解析、草稿/发布 Schema 校验、值标准化清洗、运行时校验、
 * 语义值比较、动态默认值解析、批量展示回显与摘要生成能力。
 *
 * @param <P> 字段强类型扩展配置 {@code props} 模型
 * @param <V> 字段规范化后的存储值类型
 */
public abstract class AbstractFormFieldHandler<P, V> {

    /**
     * 一级字段类型枚举（自定义组件固定返回 {@link DynamicFormFieldType#CUSTOM}）
     */
    public abstract DynamicFormFieldType fieldType();

    /**
     * 二级自定义字段类型编码（基础字段返回 {@code null}）
     */
    public String customType() {
        return null;
    }

    /**
     * 字段分类：{@code BASIC} 或 {@code CUSTOM}
     */
    public String category() {
        return FieldOperatorConstants.CATEGORY_BASIC;
    }

    /**
     * 字段中文名称
     */
    public abstract String label();

    /**
     * 默认扩展配置 {@code props}
     */
    public Map<String, Object> defaultProps() {
        return Collections.emptyMap();
    }

    /**
     * 是否支持远程选项数据源 {@code optionSource}（默认不支持）
     */
    public boolean supportsOptionSource() {
        return false;
    }

    /**
     * 作为联动目标字段时支持的动作集合
     */
    public List<DynamicFormLinkageActionType> supportedLinkageActions() {
        return FieldOperatorConstants.COMMON_AND_VALUE_ACTIONS;
    }

    /**
     * 声明可参与联动与流程网关条件比较的维度列表（普通字段默认仅自身空子键维度）
     */
    public List<ComparableDimension> comparableDimensions(DynamicFormFieldVO field) {
        return List.of(new ComparableDimension(
                "",
                label(),
                defaultValueType(),
                FieldOperatorConstants.LEGACY_STANDARD_OPERATORS
        ));
    }

    /**
     * 默认单维度值类型（供默认 {@link #comparableDimensions} 复用）
     */
    protected FieldValueType defaultValueType() {
        return FieldValueType.STRING;
    }

    /**
     * 构造字段类型元数据描述符（供 {@code GET /dynamicForm/fieldTypes} 输出）
     */
    public FieldTypeDescriptor descriptor() {
        return new FieldTypeDescriptor(
                fieldType(),
                customType(),
                category(),
                label(),
                defaultProps(),
                supportedLinkageActions(),
                comparableDimensions(null)
        );
    }

    /**
     * 返回指定子维度支持的条件运算符集合（子维度不存在时返回空集合）
     */
    public Set<String> supportedOperators(DynamicFormFieldVO field, String subKey) {
        String normalizedSub = subKey == null ? "" : subKey.trim();
        for (ComparableDimension dim : comparableDimensions(field)) {
            if (normalizedSub.equals(dim.subKey())) {
                return new LinkedHashSet<>(dim.operators());
            }
        }
        return Collections.emptySet();
    }

    /**
     * 判断指定子维度是否受当前字段支持
     */
    public boolean supportsSubKey(DynamicFormFieldVO field, String subKey) {
        String normalizedSub = subKey == null ? "" : subKey.trim();
        return comparableDimensions(field).stream()
                .anyMatch(dim -> normalizedSub.equals(dim.subKey()));
    }

    /**
     * 将松散的 {@code field.props} JSON 对象解析为强类型配置对象
     */
    public P parseProps(Object rawProps) {
        return null;
    }

    /**
     * 草稿保存时的轻量级字段校验（子类可按需覆写）
     */
    public void validateDraftSchema(DynamicFormFieldVO field) {
        // 默认不施加额外草稿约束，基础通用校验由 FormSchemaValidator 统一完成
    }

    /**
     * 发布前的字段专属 Schema 全量校验（含 props、defaultValue、选项与范围等）
     */
    public abstract void validateDeploySchema(DynamicFormFieldVO field);

    /**
     * 填报提交前的字段值标准化清洗（去重、类型规整、兼容空值清空覆写）
     */
    @SuppressWarnings("unchecked")
    public V normalizeValue(DynamicFormFieldDO field, Object rawValue) {
        return (V) rawValue;
    }

    /**
     * 字段专属空值判定
     */
    public boolean isEmpty(Object value) {
        return FieldCompareUtils.isLegacyEmpty(value);
    }

    /**
     * 运行时填报数据校验
     */
    public abstract void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx);

    /**
     * 校验条件规则中的目标比较值是否符合当前字段与运算符要求（供发布前与网关校验复用）
     */
    public void validateConditionValue(DynamicFormFieldVO field,
                                       String subKey,
                                       String operator,
                                       Object targetValue,
                                       String errorPrefix) {
        String op = operator == null ? "" : operator.trim().toUpperCase();
        if (FieldOperatorConstants.NO_VALUE_OPERATORS.contains(op)) {
            return;
        }
        if (FieldOperatorConstants.REGEX.equals(op)) {
            if (targetValue == null) {
                throw new BaseBusinessException(errorPrefix + " REGEX 条件缺少触发值");
            }
            try {
                Pattern.compile(String.valueOf(targetValue));
            } catch (PatternSyntaxException ex) {
                throw new BaseBusinessException(errorPrefix + " 正则表达式无效");
            }
            return;
        }
        if (FieldOperatorConstants.NUMERIC_OPERATORS.contains(op) && targetValue != null) {
            try {
                Double.parseDouble(String.valueOf(targetValue));
            } catch (NumberFormatException ex) {
                throw new BaseBusinessException(errorPrefix + " 触发值必须是数字");
            }
            return;
        }
        if (FieldOperatorConstants.COLLECTION_OPERATORS.contains(op)) {
            if (targetValue == null) {
                throw new BaseBusinessException(errorPrefix + " 触发值不能为空");
            }
            if (targetValue instanceof Collection<?> c && c.isEmpty()) {
                throw new BaseBusinessException(errorPrefix + " 触发值数组不能为空");
            }
        }
    }

    /**
     * 语义级字段值比较（同时服务表单联动引擎与流程网关条件引擎）
     */
    public boolean compare(DynamicFormFieldDO field,
                           Object actual,
                           String subKey,
                           String operator,
                           Object expected) {
        if (StringUtils.hasText(operator)) {
            String op = operator.trim().toUpperCase();
            if (FieldOperatorConstants.EMPTY.equals(op)) {
                return isEmpty(actual);
            }
            if (FieldOperatorConstants.NOT_EMPTY.equals(op)) {
                return !isEmpty(actual);
            }
        }
        return FieldCompareUtils.compareLegacy(actual, operator, expected);
    }

    /**
     * 解析填报态动态默认值（默认直接返回字段静态 {@code defaultValue}）
     */
    public Object resolveDefaultValue(DynamicFormFieldVO field, FieldDefaultValueContext ctx) {
        return field == null ? null : field.getDefaultValue();
    }

    /**
     * 批量水合展示值 {@code displayValue}，返回列表与入参 {@code rawValues} 严格 1:1 位置对应
     * <p>
     * 基础字段默认无需额外展示元数据，返回与入参等长的 {@code null} 列表；自定义组件可覆写实现批量查询杜绝 N+1。
     */
    public List<Object> batchEnrichDisplay(DynamicFormFieldVO field, List<Object> rawValues) {
        if (CollectionUtils.isEmpty(rawValues)) {
            return Collections.emptyList();
        }
        return new ArrayList<>(Collections.nCopies(rawValues.size(), null));
    }

    /**
     * 生成纯文本展示摘要（默认对基础标量返回字符串，空值返回 {@code null}）
     */
    public String formatSummary(DynamicFormFieldVO field, Object rawValue, Object displayValue) {
        if (isEmpty(rawValue)) {
            return null;
        }
        if (rawValue instanceof String s) {
            return s.trim();
        }
        if (rawValue instanceof Number || rawValue instanceof Boolean) {
            return String.valueOf(rawValue);
        }
        return null;
    }

    /* ========== 子类复用的通用校验工具 ========== */

    protected static void validateLengthRange(String title, Integer minLength, Integer maxLength) {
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

    protected static void validateCountRange(String title, Integer min, Integer max, String unit) {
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

    protected static List<?> extractList(Object value) {
        return value instanceof List<?> list ? list : Collections.emptyList();
    }

    protected static boolean hasText(Object value) {
        return value != null && StringUtils.hasText(value.toString());
    }

    protected static String trimToNull(Object raw) {
        if (raw == null) {
            return null;
        }
        String str = raw.toString().trim();
        return str.isEmpty() ? null : str;
    }

}
