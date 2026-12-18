package com.cat.simple.form.field.basic;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 多行文本字段（{@code TEXTAREA}）处理器
 */
@Component
public class TextareaFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.TEXTAREA;
    }

    @Override
    public String label() {
        return "多行文本";
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.STRING;
    }

    @Override
    public List<DynamicFormLinkageActionType> supportedLinkageActions() {
        return BasicFieldValidationSupport.TEXT_LINKAGE_ACTIONS;
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
        validateLengthRange(title, field.getMinLength(), field.getMaxLength());
        if (field.getMin() != null && field.getMin() < 1) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最小行数不能小于1");
        }
        if (field.getMin() != null && field.getMax() != null && field.getMax() < field.getMin()) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最大行数不能小于最小行数");
        }
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String strVal = BasicFieldValidationSupport.validateScalarCommonBeforeFormat(field, value, ctx);
        if (strVal == null) {
            return;
        }
        BasicFieldValidationSupport.validateScalarLengthAndPattern(field, strVal, ctx);
    }

}
