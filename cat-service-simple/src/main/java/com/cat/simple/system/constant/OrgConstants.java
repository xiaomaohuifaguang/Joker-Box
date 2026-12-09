package com.cat.simple.system.constant;

import com.cat.common.cache.CacheKey;

import java.time.Duration;

/**
 * 组织机构模块常量
 */
public final class OrgConstants {

    private OrgConstants() {
    }

    /**
     * 顶级虚拟根节点 ID
     */
    public static final Integer ROOT_PARENT_ID = -1;

    /**
     * 顶级虚拟根节点名称
     */
    public static final String ROOT_ORG_NAME = "全部";

    /**
     * 组织机构树缓存（由 CacheService 自动拼接服务名前缀并携带 24 小时过期时间）
     */
    public static final CacheKey ORG_TREE = CacheKey.of("org:tree", Duration.ofHours(24));

}
