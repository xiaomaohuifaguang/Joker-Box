package com.cat.simple.form.field.basic;

import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;

/**
 * 时间字段（{@code TIME}）处理器
 */
@Component
public class TimeFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.TIME;
    }

    @Override
    public String label() {
        return "时间";
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.TIME;
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        if (hasText(field.getDefaultValue())) {
            BasicFieldValidationSupport.parseStrictTime(
                    field.getDefaultValue().toString(),
                    "字段 \"" + field.getTitle() + "\" 默认时间格式不正确，应为 HH:mm 或 HH:mm:ss");
        }
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String strVal = BasicFieldValidationSupport.validateScalarCommonBeforeFormat(field, value, ctx);
        if (strVal == null) {
            return;
        }
        BasicFieldValidationSupport.parseStrictTime(strVal, field.getTitle() + " 时间格式不正确，应为 HH:mm 或 HH:mm:ss");
        BasicFieldValidationSupport.validateScalarLengthAndPattern(field, strVal, ctx);
    }

}
