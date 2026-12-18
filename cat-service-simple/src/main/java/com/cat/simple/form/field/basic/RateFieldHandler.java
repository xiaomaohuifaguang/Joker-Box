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
 * 评分字段（{@code RATE}）处理器
 */
@Component
public class RateFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.RATE;
    }

    @Override
    public String label() {
        return "评分";
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.NUMBER;
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
        if (field.getMax() != null && field.getMax() < 1) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最大分值不能小于1");
        }
        if (hasText(field.getDefaultValue())) {
            double val = parseNumberOrThrow(field.getDefaultValue().toString(), "字段 \"" + title + "\" 默认值必须是数字");
            if (val < 0 || (field.getMax() != null && val > field.getMax())) {
                throw new BaseBusinessException("字段 \"" + title + "\" 默认值超出评分范围");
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
        double num = parseNumberOrThrow(strVal, title + " 评分值必须是数字");
        double max = field.getMax() != null ? field.getMax() : 5;
        if (num < 0 || num > max) {
            throw new BaseBusinessException(title + " 评分值需在 0-" + max + " 之间");
        }
        BasicFieldValidationSupport.validateScalarLengthAndPattern(field, strVal, ctx);
    }

}
