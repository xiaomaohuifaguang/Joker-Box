package com.cat.simple.auth.security;

import com.cat.common.security.model.LoginUser;
import com.cat.common.security.spi.EndpointAuthorizer;
import com.cat.simple.system.constant.PermissionConstants;
import com.cat.simple.system.service.RoleService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 本地动态接口授权 SPI 实现：按 6 步裁决顺序（内部超管 → 自服务 → PUBLIC → LOGIN/ADMIN_LOGIN → ROLE → 拒绝）判定访问权限。
 */
@Component
@RequiredArgsConstructor
public class LocalEndpointAuthorizer implements EndpointAuthorizer {

    /**
     * 已登录用户的个人自服务与表单/组织基础读接口：登录态有效即放行，未登录仍由下游拒绝并返回 401
     */
    private static final Set<String> AUTHENTICATED_SELF_PATHS = Set.of(
            "/auth/logout",
            "/auth/userInfo",
            "/auth/changePassword",
            "/auth/updateUserInfo",
            "/auth/avatarUpload",
            "/org/getOrgTree",
            "/org/selectorInitByIds",
            "/user/selectorByScope",
            "/user/selectorInitByIds",
            "/dynamicForm/fieldTypes",
            "/dynamicForm/custom/action"
    );

    private final RoleService roleService;

    @Override
    public boolean isAllowed(LoginUser loginUser, String serviceName, String method, String path) {
        if (PermissionConstants.isSuperAdmin(loginUser)) {
            return true;
        }
        if (loginUser != null && AUTHENTICATED_SELF_PATHS.contains(path)) {
            return true;
        }
        return roleService.allow(loginUser, serviceName, path);
    }

}
