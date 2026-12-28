package com.cat.simple.system.constant;

import com.cat.common.cache.CacheKey;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.system.model.entity.PermissionDO;

import java.time.Duration;
import java.util.Comparator;

/**
 * 权限资源与 RBAC 鉴权常量
 */
public final class PermissionConstants {

    private PermissionConstants() {
    }

    /**
     * 统一根节点父级 ID（配合 scope 区分前后台）
     */
    public static final Integer ROOT_PARENT_ID = 0;

    /**
     * 节点状态：启用
     */
    public static final String STATUS_ENABLED = "1";

    /**
     * 节点状态：停用
     */
    public static final String STATUS_DISABLED = "0";

    /**
     * 全量权限节点缓存（String JSON List，7 天 TTL）
     */
    public static final CacheKey ALL_PERMISSIONS = CacheKey.of("perm:all", Duration.ofDays(7));

    /**
     * 角色权限 Hash 缓存（field = roleId，7 天 TTL）
     */
    public static final CacheKey ROLE_PERMISSIONS = CacheKey.of("role:perms", Duration.ofDays(7));

    /**
     * 统一节点排序规则：sort ASC, id ASC
     */
    public static final Comparator<PermissionDO> PERMISSION_ORDER = Comparator
            .comparing((PermissionDO p) -> p.getSort() == null ? 0 : p.getSort())
            .thenComparing(PermissionDO::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    /**
     * 后端内部超管判定（严禁对外暴露给前端；不采信普通子管理员的 loginUser.isAdmin()）
     */
    public static boolean isSuperAdmin(LoginUser loginUser) {
        if (loginUser == null) {
            return false;
        }
        return UserConstants.SUPER_ADMIN_USER_ID.equals(loginUser.getUserId())
                || (loginUser.getRoleIds() != null && loginUser.getRoleIds().contains(RoleConstants.ROLE_ADMIN_ID));
    }

}
