package com.cat.simple.file.constant;

/**
 * 文件模块常量（S3 对象前缀与历史存储路径保持完全一致）
 */
public final class FileConstants {

    private FileConstants() {
    }

    /**
     * 云盘根目录父 ID
     */
    public static final String ROOT_PARENT_ID = "0";

    /**
     * 云盘文件 S3 存储前缀
     */
    public static final String CLOUD_DRIVE_PREFIX = "/码头云盘/";

    /**
     * 用户头像 S3 存储前缀
     */
    public static final String AVATAR_PREFIX = "/头像/";

    /**
     * 动态表单附件 S3 存储前缀
     */
    public static final String DYNAMIC_FORM_PREFIX = "/动态表单/";

    /**
     * AI Agent 文件 S3 存储前缀
     */
    public static final String AGENT_FILE_PREFIX = "/AGENT_FILE/";

}
