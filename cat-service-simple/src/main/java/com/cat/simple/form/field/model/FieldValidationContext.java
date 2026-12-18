package com.cat.simple.form.field.model;

import com.cat.common.security.model.LoginUser;
import com.cat.simple.form.support.LinkageEngine;

/**
 * 字段运行时提交值校验上下文
 *
 * @param required  合并联动覆写后的最终必填状态
 * @param effect    当前字段命中的联动效果（可为 {@code null}）
 * @param loginUser 当前登录用户（可为 {@code null}）
 */
public record FieldValidationContext(
        boolean required,
        LinkageEngine.FieldEffect effect,
        LoginUser loginUser
) {
}
