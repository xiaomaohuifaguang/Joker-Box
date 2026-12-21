package com.cat.simple.form.field.basic;

import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;

/**
 * 日期时间字段（{@code DATETIME}）处理器
 */
@Component
public class DateTimeFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.DATETIME;
    }

    @Override
    public String label() {
        return "日期时间";
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.DATETIME;
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        if (hasText(field.getDefaultValue())) {
            BasicFieldValidationSupport.parseStrictDateTime(
                    field.getDefaultValue().toString(),
                    "字段 \"" + field.getTitle() + "\" 默认日期时间格式不正确");
        }
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String strVal = BasicFieldValidationSupport.validateScalarCommonBeforeFormat(field, value, ctx);
        if (strVal == null) {
            return;
        }
        BasicFieldValidationSupport.parseStrictDateTime(strVal, field.getTitle() + " 日期时间格式不正确");
        BasicFieldValidationSupport.validateScalarLengthAndPattern(field, strVal, ctx);
    }

}
