package com.cat.simple.system.constant;

import com.cat.common.cache.CacheKey;

import java.time.Duration;

/**
 * 菜单与 RBAC 权限相关常量
 */
public final class MenuConstants {

    private MenuConstants() {
    }

    /**
     * 后台菜单根类型 / 根父 ID
     */
    public static final Integer MENU_TYPE_ADMIN = -1;

    /**
     * 前台菜单根类型 / 根父 ID
     */
    public static final Integer MENU_TYPE_FRONT = -2;

    /**
     * 超级管理员角色 ID
     */
    public static final Integer ROLE_ADMIN_ID = 1;

    /**
     * 匿名角色缓存字段名
     */
    public static final String ANONYMOUS_ROLE = "ROLE_ANONYMOUS";

    /**
     * 全部菜单缓存（配合 getListOrLoad 使用）
     */
    public static final CacheKey ALL_MENUS = CacheKey.of("menu:all", Duration.ofDays(7));

    /**
     * 角色菜单 Hash 缓存（field = roleId 或 ROLE_ANONYMOUS，变更时整 key 一键失效）
     */
    public static final CacheKey ROLE_MENUS = CacheKey.of("role:menus", Duration.ofDays(7));

}
