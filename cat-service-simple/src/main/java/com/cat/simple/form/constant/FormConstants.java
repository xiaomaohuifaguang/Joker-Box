package com.cat.simple.form.constant;

import com.cat.common.cache.CacheKey;

import java.time.Duration;

/**
 * 动态表单域业务常量
 */
public final class FormConstants {

    private FormConstants() {
    }

    /** 草稿版本标识 */
    public static final String VERSION_DRAFT = "DRAFT";

    /** 状态：0 草稿 */
    public static final String STATUS_DRAFT = "0";

    /** 状态：1 已发布 */
    public static final String STATUS_PUBLISHED = "1";

    /** 状态：-1 已停用 */
    public static final String STATUS_STOPPED = "-1";

    /** 逻辑删除标志：0 未删除 */
    public static final String DELETED_FALSE = "0";

    /** 必填标识：1 必填 */
    public static final String REQUIRED_TRUE = "1";

    /** 必填标识：0 选填 */
    public static final String REQUIRED_FALSE = "0";

    /** 分组默认展开 */
    public static final String COLLAPSED_OPEN = "0";

    /** 分组默认折叠 */
    public static final String COLLAPSED_CLOSED = "1";

    /** 联动条件节点类型：逻辑与 */
    public static final String NODE_TYPE_AND = "AND";

    /** 联动条件节点类型：逻辑或 */
    public static final String NODE_TYPE_OR = "OR";

    /** 联动条件节点类型：条件叶子 */
    public static final String NODE_TYPE_CONDITION = "CONDITION";

    /** 选项来源：静态 */
    public static final String OPTION_SOURCE_STATIC = "STATIC";

    /** 选项来源：同源接口 */
    public static final String OPTION_SOURCE_API = "API";

    /** 已发布版本表单结构快照缓存（String JSON，key = form:schema:{formId}:{version}，1 小时过期） */
    public static final CacheKey PUBLISHED_FORM_SCHEMA = CacheKey.of("form:schema", Duration.ofHours(1));

}
