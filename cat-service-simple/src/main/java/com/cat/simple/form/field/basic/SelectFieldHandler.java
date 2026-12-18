package com.cat.simple.form.field.basic;

import com.cat.simple.form.enums.DynamicFormFieldType;
import org.springframework.stereotype.Component;

/**
 * 下拉单选字段（{@code SELECT}）处理器
 */
@Component
public class SelectFieldHandler extends AbstractSingleOptionFieldHandler {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.SELECT;
    }

    @Override
    public String label() {
        return "下拉单选";
    }

}
