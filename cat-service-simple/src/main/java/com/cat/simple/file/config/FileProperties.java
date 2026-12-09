package com.cat.simple.file.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 文件模块业务配置
 */
@Data
@Component
@ConfigurationProperties(prefix = "cat.file")
public class FileProperties {

    /**
     * 普通用户单文件上传上限（字节），默认 100 MB（管理员不受此限）
     */
    private long maxNormalUserSizeBytes = 100L * 1024 * 1024;

    /**
     * 头像单文件上传上限（字节），默认 10 MB
     */
    private long maxAvatarSizeBytes = 10L * 1024 * 1024;

    /**
     * 本地临时文件落盘目录（供 Agent 等场景临时读取使用，不配置时自动使用系统临时目录）
     */
    private String localTmpDir = "";

}
