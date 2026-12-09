package com.cat.simple.system.constant;

import com.cat.common.cache.CacheKey;

import java.time.Duration;

/**
 * 用户模块常量
 */
public final class UserConstants {

    private UserConstants() {
    }

    /**
     * 超级管理员用户 ID（不可删除、不可撤销超管角色）
     */
    public static final Integer SUPER_ADMIN_USER_ID = 1;

    /**
     * 默认重置密码
     */
    public static final String DEFAULT_PASSWORD = "12345678";

    /**
     * 用户类型：普通用户（预留扩展）
     */
    public static final String USER_TYPE_NORMAL = "0";

    /**
     * 登录用户信息缓存（String，key = login:user:{userId}）
     */
    public static final CacheKey LOGIN_USER = CacheKey.of("login:user", Duration.ofDays(7));

    /**
     * 用户有效令牌集合缓存（ZSet，key = token:{userId}，member = jti，score = 过期时间戳 ms）
     */
    public static final CacheKey USER_TOKENS = CacheKey.of("token", Duration.ofDays(7));

    /**
     * 用户扩展信息缓存（String，key = user:extend:{userId}）
     */
    public static final CacheKey USER_EXTEND = CacheKey.of("user:extend", Duration.ofDays(7));

}
