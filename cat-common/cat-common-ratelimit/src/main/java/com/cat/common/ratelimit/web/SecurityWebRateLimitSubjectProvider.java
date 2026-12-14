package com.cat.common.ratelimit.web;

import com.cat.common.security.model.LoginUser;
import com.cat.common.security.util.SecurityUtils;

/**
 * Web + Security 联合主体解析器：通过 {@link SecurityUtils} 读取当前登录用户 ID 与管理员标记，
 * 与 {@code cat-common-security} 零硬耦合（仅在类路径存在 {@code SecurityUtils} 时装配）。
 */
public class SecurityWebRateLimitSubjectProvider extends WebRateLimitSubjectProvider {

    public SecurityWebRateLimitSubjectProvider(boolean trustProxyHeaders) {
        super(trustProxyHeaders);
    }

    @Override
    public String getUserId() {
        LoginUser user = SecurityUtils.getLoginUserOrNull();
        return (user == null || user.getUserId() == null) ? null : String.valueOf(user.getUserId());
    }

    @Override
    public boolean isAdmin() {
        return SecurityUtils.isAdmin();
    }

}
