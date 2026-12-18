package com.cat.simple.form.enums;

/**
 * 动态表单字段类型枚举（与历史库 {@code cat_dynamic_form_field.type} 枚举名 100% 兼容）
 */
public enum DynamicFormFieldType {
    INPUT,
    NUMBER,
    SELECT,
    MULTISELECT,
    RADIO,
    CHECKBOX,
    DATE,
    DATETIME,
    TIME,
    SWITCH,
    TEXTAREA,
    UPLOAD,
    RATE,
    SLIDER,
    COLOR,
    CASCADER,
    MULTICASCADER,
    DATERANGE,
    TABLE,
    /** 自定义组件字段（二级类型由 customType 指定） */
    CUSTOM
}
