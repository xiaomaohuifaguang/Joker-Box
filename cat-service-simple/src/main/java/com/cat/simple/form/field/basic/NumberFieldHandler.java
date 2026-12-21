package com.cat.simple.form.field.basic;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 数字字段（{@code NUMBER}）处理器
 */
@Component
public class NumberFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.NUMBER;
    }

    @Override
    public String label() {
        return "数字";
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.NUMBER;
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
        if (field.getMin() != null && field.getMax() != null && field.getMax() < field.getMin()) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最大值不能小于最小值");
        }
        if (hasText(field.getDefaultValue())) {
            BasicFieldValidationSupport.parseStrictDecimal(
                    field.getDefaultValue().toString(), "字段 \"" + title + "\" 默认值必须是数字");
        }
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String strVal = BasicFieldValidationSupport.validateScalarCommonBeforeFormat(field, value, ctx);
        if (strVal == null) {
            return;
        }
        String title = field.getTitle();
        BasicFieldValidationSupport.validateScalarLengthAndPattern(field, strVal, ctx);
        BigDecimal num = BasicFieldValidationSupport.parseStrictDecimal(strVal, title + " 必须为数字");
        if (field.getMin() != null && num.compareTo(BigDecimal.valueOf(field.getMin())) < 0) {
            throw new BaseBusinessException(title + " 不能小于 " + field.getMin());
        }
        if (field.getMax() != null && num.compareTo(BigDecimal.valueOf(field.getMax())) > 0) {
            throw new BaseBusinessException(title + " 不能大于 " + field.getMax());
        }
    }

}
