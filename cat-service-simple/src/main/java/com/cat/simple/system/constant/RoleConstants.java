package com.cat.simple.system.constant;

import com.cat.common.cache.CacheKey;

import java.time.Duration;

/**
 * 角色模块常量
 */
public final class RoleConstants {

    private RoleConstants() {
    }

    /**
     * 超级管理员角色 ID（不可删除，默认拥有全部接口权限）
     */
    public static final Integer ROLE_ADMIN_ID = 1;

    /**
     * 默认普通用户角色 ID（不可删除）
     */
    public static final Integer ROLE_DEFAULT_ID = 2;

    /**
     * 全量角色列表缓存（数据量极小，用于下拉选择器与 CurrentUserVO 组装）
     */
    public static final CacheKey ALL_ROLES = CacheKey.of("role:all", Duration.ofHours(6));

    /**
     * 接口路径鉴权缓存（Hash，field = "{server}:{path}"，value = 白名单标识 + 允许角色 ID 集合）
     */
    public static final CacheKey API_PATH_AUTH = CacheKey.of("role:api:auth", Duration.ofHours(6));

}
