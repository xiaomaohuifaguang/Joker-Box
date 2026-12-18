package com.cat.simple.form.field.basic;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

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
        if (field.getDefaultValue() != null) {
            List<?> arr = extractList(field.getDefaultValue());
            if (arr.size() != 2) {
                throw new BaseBusinessException("字段 \"" + title + "\" 默认值必须是包含两个日期的数组");
            }
            for (Object item : arr) {
                if (item == null || !StringUtils.hasText(String.valueOf(item))) {
                    throw new BaseBusinessException("字段 \"" + title + "\" 默认日期值不能为空");
                }
            }
        }
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String title = field.getTitle();
        List<?> arr = extractList(value);
        if (ctx.required() && arr.isEmpty()) {
            throw new BaseBusinessException(title + " 必填");
        }
        if (!arr.isEmpty() && arr.size() != 2) {
            throw new BaseBusinessException(title + " 日期区间必须包含开始和结束两个日期");
        }
    }

}
