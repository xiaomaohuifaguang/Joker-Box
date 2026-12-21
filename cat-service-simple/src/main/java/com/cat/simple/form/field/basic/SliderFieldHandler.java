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
            BigDecimal val = BasicFieldValidationSupport.parseStrictDecimal(
                    field.getDefaultValue().toString(), "字段 \"" + title + "\" 默认值必须是数字");
            if ((field.getMin() != null && val.compareTo(BigDecimal.valueOf(field.getMin())) < 0)
                    || (field.getMax() != null && val.compareTo(BigDecimal.valueOf(field.getMax())) > 0)) {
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
        BigDecimal num = BasicFieldValidationSupport.parseStrictDecimal(strVal, title + " 滑块值必须是数字");
        if ((field.getMin() != null && num.compareTo(BigDecimal.valueOf(field.getMin())) < 0)
                || (field.getMax() != null && num.compareTo(BigDecimal.valueOf(field.getMax())) > 0)) {
            throw new BaseBusinessException(title + " 滑块值需在 " + field.getMin() + "-" + field.getMax() + " 之间");
        }
        BasicFieldValidationSupport.validateScalarLengthAndPattern(field, strVal, ctx);
    }

}
