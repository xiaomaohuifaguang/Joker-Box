package com.cat.simple.form.enums;

/**
 * 动态表单字段联动动作类型（与历史库 {@code cat_dynamic_form_linkage_rule.action_type} 100% 兼容）
 */
public enum DynamicFormLinkageActionType {
    /** 显示 */
    SHOW,
    /** 隐藏 */
    HIDE,
    /** 必填 */
    REQUIRED,
    /** 禁用 */
    DISABLED,
    /** 启用 */
    ENABLED,
    /** 设置正则 */
    SET_PATTERN,
    /** 设置宽度 */
    SET_SPAN,
    /** 设置选项 */
    OPTION,
    /** 设置值 */
    VALUE
}
