package com.cat.simple.form.field.model;

import com.cat.common.security.model.LoginUser;
import com.cat.simple.system.model.vo.OrgTreeVO;

/**
 * 动态默认值解析上下文
 *
 * @param loginUser 当前登录用户（可为 {@code null}）
 * @param orgTree   当前完整组织机构树缓存快照（可为 {@code null}，按需懒用）
 */
public record FieldDefaultValueContext(
        LoginUser loginUser,
        OrgTreeVO orgTree
) {
}
