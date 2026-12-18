package com.cat.simple.form.field.basic;

import com.cat.simple.form.enums.DynamicFormFieldType;
import org.springframework.stereotype.Component;

/**
 * 多选框字段（{@code CHECKBOX}）处理器
 */
@Component
public class CheckboxFieldHandler extends AbstractMultiOptionFieldHandler {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.CHECKBOX;
    }

    @Override
    public String label() {
        return "多选框";
    }

}
