package com.cat.simple.form.field.basic;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.FieldOperatorConstants;
import com.cat.simple.form.field.model.ComparableDimension;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.schema.DynamicFormTableColumn;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 动态表格字段（{@code TABLE}）处理器
 */
@Component
public class TableFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.TABLE;
    }

    @Override
    public String label() {
        return "动态表格";
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.TABLE_ROWS;
    }

    @Override
    public List<DynamicFormLinkageActionType> supportedLinkageActions() {
        return FieldOperatorConstants.COMMON_LINKAGE_ACTIONS;
    }

    @Override
    public List<ComparableDimension> comparableDimensions(DynamicFormFieldVO field) {
        return List.of(new ComparableDimension(
                "",
                label(),
                FieldValueType.TABLE_ROWS,
                FieldOperatorConstants.LEGACY_STANDARD_OPERATORS
        ));
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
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

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String title = field.getTitle();
        if (value != null && !(value instanceof List<?>)) {
            throw new BaseBusinessException(title + " 值格式错误，应为行对象数组");
        }
        List<?> arr = extractList(value);
        if (ctx.required() && arr.isEmpty()) {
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

}
