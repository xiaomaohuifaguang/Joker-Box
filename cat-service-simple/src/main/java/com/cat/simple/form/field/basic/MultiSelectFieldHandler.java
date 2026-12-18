package com.cat.simple.form.field.basic;

import com.cat.simple.form.enums.DynamicFormFieldType;
import org.springframework.stereotype.Component;

/**
 * 下拉多选字段（{@code MULTISELECT}）处理器
 */
@Component
public class MultiSelectFieldHandler extends AbstractMultiOptionFieldHandler {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.MULTISELECT;
    }

    @Override
    public String label() {
        return "下拉多选";
    }

}
