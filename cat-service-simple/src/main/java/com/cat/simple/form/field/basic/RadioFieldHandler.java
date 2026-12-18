package com.cat.simple.form.field.basic;

import com.cat.simple.form.enums.DynamicFormFieldType;
import org.springframework.stereotype.Component;

/**
 * 单选框字段（{@code RADIO}）处理器
 */
@Component
public class RadioFieldHandler extends AbstractSingleOptionFieldHandler {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.RADIO;
    }

    @Override
    public String label() {
        return "单选框";
    }

}
