package com.cat.simple.form.field.model;

import com.cat.common.security.model.LoginUser;

import java.util.Map;

/**
 * 自定义字段通用动作执行上下文
 */
public record CustomActionContext(
        String formId,
        String fieldId,
        Map<String, Object> formData,
        LoginUser loginUser
) {
}
