package com.cat.simple.form.field.basic;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * 开关字段（{@code SWITCH}）处理器
 */
@Component
public class SwitchFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.SWITCH;
    }

    @Override
    public String label() {
        return "开关";
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.BOOLEAN;
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        if (hasText(field.getDefaultValue())) {
            String dv = field.getDefaultValue().toString().trim().toLowerCase(Locale.ROOT);
            if (!"true".equals(dv) && !"false".equals(dv) && !"1".equals(dv) && !"0".equals(dv)) {
                throw new BaseBusinessException("字段 \"" + field.getTitle() + "\" 默认值必须是布尔值");
            }
        }
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String strVal = BasicFieldValidationSupport.validateScalarCommonBeforeFormat(field, value, ctx);
        if (strVal == null) {
            return;
        }
        String sv = strVal.trim().toLowerCase(Locale.ROOT);
        if (!"true".equals(sv) && !"false".equals(sv) && !"1".equals(sv) && !"0".equals(sv)) {
            throw new BaseBusinessException(field.getTitle() + " 值必须是布尔类型");
        }
        BasicFieldValidationSupport.validateScalarLengthAndPattern(field, strVal, ctx);
    }

}
