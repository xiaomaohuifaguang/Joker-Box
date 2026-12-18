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
 * 滑块字段（{@code SLIDER}）处理器
 */
@Component
public class SliderFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.SLIDER;
    }

    @Override
    public String label() {
        return "滑块";
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.NUMBER;
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
        if (field.getMax() != null && field.getMin() != null && field.getMax() <= field.getMin()) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最大值必须大于最小值");
        }
        if (hasText(field.getDefaultValue())) {
            double val = parseNumberOrThrow(field.getDefaultValue().toString(), "字段 \"" + title + "\" 默认值必须是数字");
            if ((field.getMin() != null && val < field.getMin())
                    || (field.getMax() != null && val > field.getMax())) {
                throw new BaseBusinessException("字段 \"" + title + "\" 默认值超出滑块范围");
            }
        }
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String strVal = BasicFieldValidationSupport.validateScalarCommonBeforeFormat(field, value, ctx);
        if (strVal == null) {
            return;
        }
        String title = field.getTitle();
        double num = parseNumberOrThrow(strVal, title + " 滑块值必须是数字");
        if ((field.getMin() != null && num < field.getMin())
                || (field.getMax() != null && num > field.getMax())) {
            throw new BaseBusinessException(title + " 滑块值需在 " + field.getMin() + "-" + field.getMax() + " 之间");
        }
        BasicFieldValidationSupport.validateScalarLengthAndPattern(field, strVal, ctx);
    }

}
