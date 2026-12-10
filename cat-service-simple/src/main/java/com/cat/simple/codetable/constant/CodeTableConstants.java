package com.cat.simple.codetable.constant;

import com.cat.common.cache.CacheKey;

import java.time.Duration;
import java.util.regex.Pattern;

/**
 * 数据字典（码表）模块常量与缓存 Key 定义
 */
public final class CodeTableConstants {

    private CodeTableConstants() {
    }

    /**
     * 启用状态
     */
    public static final String STATUS_ENABLED = "1";

    /**
     * 停用状态
     */
    public static final String STATUS_DISABLED = "0";

    /**
     * 树形结构标识：是
     */
    public static final String TREE_TRUE = "1";

    /**
     * 树形结构标识：否
     */
    public static final String TREE_FALSE = "0";

    /**
     * 逻辑删除标记：已删除
     */
    public static final String DELETED_TRUE = "1";

    /**
     * 逻辑删除标记：正常
     */
    public static final String DELETED_FALSE = "0";

    /**
     * 码表编码格式正则（字母开头，允许字母、数字、下划线、点、中划线，总长度 1~64）
     */
    public static final String CODE_REGEX = "^[a-zA-Z][a-zA-Z0-9_.-]{0,63}$";

    /**
     * 码表编码格式预编译正则
     */
    public static final Pattern CODE_PATTERN = Pattern.compile(CODE_REGEX);

    /**
     * 0/1 开关标志正则
     */
    public static final String FLAG_REGEX = "^[01]$";

    /**
     * 码表选项列表缓存（按码表编码缓存启用态选项，数据结构：JSON List，Key 模板：codeTable:options:{code}，TTL：6 小时）
     */
    public static final CacheKey CODE_OPTIONS = CacheKey.of("codeTable:options", Duration.ofHours(6));

}
