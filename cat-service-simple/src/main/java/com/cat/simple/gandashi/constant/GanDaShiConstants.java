package com.cat.simple.gandashi.constant;

/**
 * 干大事论坛模块常量定义
 */
public final class GanDaShiConstants {

    private GanDaShiConstants() {
    }

    /**
     * OpenSearch 帖子逻辑索引名（自动拼接 {@code cat.opensearch.index-prefix}）
     */
    public static final String POST_INDEX = "gan_da_shi";

    /**
     * OpenSearch 默认深度分页上限（超过后自动降级回查 MySQL）
     */
    public static final long OPENSEARCH_MAX_RESULT_WINDOW = 10_000L;

    /**
     * 未填标题时的默认标题
     */
    public static final String DEFAULT_TITLE = "无标题";

    /**
     * 摘要自动截取最大长度
     */
    public static final int DIGEST_MAX_LENGTH = 100;

}
