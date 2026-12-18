package com.cat.simple.form.field.basic;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;

/**
 * 颜色选择器字段（{@code COLOR}）处理器
 */
@Component
public class ColorFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.COLOR;
    }

    @Override
    public String label() {
        return "颜色选择";
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.STRING;
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        // 颜色字符串，发布阶段不做严格格式校验
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String strVal = BasicFieldValidationSupport.validateScalarCommonBeforeFormat(field, value, ctx);
        if (strVal == null) {
            return;
        }
        if (!strVal.matches("^#[0-9A-Fa-f]{6}$")) {
            throw new BaseBusinessException(field.getTitle() + " 颜色格式不正确，应为 #RRGGBB");
        }
        BasicFieldValidationSupport.validateScalarLengthAndPattern(field, strVal, ctx);
    }

}
