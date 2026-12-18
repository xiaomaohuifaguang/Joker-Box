package com.cat.simple.form.field.model;

/**
 * 动态表单字段可比较维度的值类型枚举（供前端条件配置器按值类型路由目标值控件）
 */
public enum FieldValueType {
    STRING,
    NUMBER,
    BOOLEAN,
    DATE,
    DATETIME,
    TIME,
    DATE_RANGE,
    OPTION_SINGLE,
    OPTION_MULTI,
    CASCADER_PATH,
    CASCADER_MULTI_PATH,
    FILE_LIST,
    TABLE_ROWS,
    ORG_ID_LIST,
    USER_ID_LIST,
    OBJECT,
    CUSTOM_ANY
}
