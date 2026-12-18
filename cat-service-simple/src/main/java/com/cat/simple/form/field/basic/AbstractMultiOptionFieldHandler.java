package com.cat.simple.form.field.basic;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Set;

/**
 * 多选选项类基础字段公共基类（{@code MULTISELECT} / {@code CHECKBOX}）
 */
abstract class AbstractMultiOptionFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public boolean supportsOptionSource() {
        return true;
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.OPTION_MULTI;
    }

    @Override
    public List<DynamicFormLinkageActionType> supportedLinkageActions() {
        return BasicFieldValidationSupport.OPTION_LINKAGE_ACTIONS;
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
        if (BasicFieldValidationSupport.isApiOptionSource(field.getOptionSource())) {
            BasicFieldValidationSupport.validateApiOptionValueStructure(title, fieldType(), field.getDefaultValue(), true);
        } else {
            if (CollectionUtils.isEmpty(field.getOptions())) {
                throw new BaseBusinessException("字段 \"" + title + "\" 缺少选项");
            }
            BasicFieldValidationSupport.validateOptions(field.getOptions(), title);
        }
        validateCountRange(title, field.getMin(), field.getMax(), "勾选数");
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String title = field.getTitle();
        if (value != null && !(value instanceof List<?>)) {
            throw new BaseBusinessException(title + " 值格式错误，应为数组");
        }
        List<?> arr = extractList(value);
        if (ctx.required() && arr.isEmpty()) {
            throw new BaseBusinessException(title + " 必填");
        }
        if (arr.isEmpty()) {
            return;
        }
        BasicFieldValidationSupport.validateSelectionBounds(title, arr.size(), field.getMin(), field.getMax());
        if (BasicFieldValidationSupport.isApiOptionSource(field.getOptionSource())) {
            BasicFieldValidationSupport.validateApiOptionValueStructure(title, fieldType(), value, false);
            return;
        }
        Set<String> optionValues = BasicFieldValidationSupport.extractOptionValues(field.getOptions());
        for (Object item : arr) {
            if (!optionValues.contains(String.valueOf(item))) {
                throw new BaseBusinessException(title + " 包含无效选项值: " + item);
            }
        }
    }

}
