package com.cat.simple.form.field.basic;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 日期区间字段（{@code DATERANGE}）处理器
 */
@Component
public class DateRangeFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.DATERANGE;
    }

    @Override
    public String label() {
        return "日期区间";
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.DATE_RANGE;
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
        BasicFieldValidationSupport.resolveDateRangeWithTime(title, field.getProps());
        if (field.getDefaultValue() != null) {
            List<?> arr = extractList(field.getDefaultValue());
            BasicFieldValidationSupport.validateDateRangeItems(title, field.getProps(), arr, true);
        }
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String title = field.getTitle();
        if (value != null && !(value instanceof List<?>)) {
            throw new BaseBusinessException(title + " 日期区间必须包含开始和结束两个日期");
        }
        List<?> arr = extractList(value);
        if (ctx.required() && arr.isEmpty()) {
            throw new BaseBusinessException(title + " 必填");
        }
        if (arr.isEmpty()) {
            return;
        }
        BasicFieldValidationSupport.validateDateRangeItems(title, field.getProps(), arr, false);
    }

}
