package com.cat.simple.form.field.basic;

import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;

/**
 * 日期字段（{@code DATE}）处理器
 */
@Component
public class DateFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.DATE;
    }

    @Override
    public String label() {
        return "日期";
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.DATE;
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        if (hasText(field.getDefaultValue())) {
            BasicFieldValidationSupport.parseStrictDate(
                    field.getDefaultValue().toString(),
                    "字段 \"" + field.getTitle() + "\" 默认日期格式不正确，应为 yyyy-MM-dd");
        }
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String strVal = BasicFieldValidationSupport.validateScalarCommonBeforeFormat(field, value, ctx);
        if (strVal == null) {
            return;
        }
        BasicFieldValidationSupport.parseStrictDate(strVal, field.getTitle() + " 日期格式不正确，应为 yyyy-MM-dd");
        BasicFieldValidationSupport.validateScalarLengthAndPattern(field, strVal, ctx);
    }

}
