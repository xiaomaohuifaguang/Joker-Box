package com.cat.common.s3.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * S3 对象存储配置属性
 */
@Data
@ConfigurationProperties(prefix = "cat.s3")
public class S3Properties {

    /**
     * 是否启用 S3 对象存储自动配置（默认开启）
     */
    private boolean enabled = true;

    /**
     * S3 服务端点（如 http://127.0.0.1:9000）
     */
    private String endpoint;

    /**
     * Access Key
     */
    private String accessKey;

    /**
     * Secret Key
     */
    private String secretKey;

    /**
     * 默认存储桶名称
     */
    private String bucketName;

    /**
     * 区域（S3 兼容服务一般忽略该值，但 AWS SDK 要求必填）
     */
    private String region = "us-east-1";

    /**
     * 是否开启路径风格访问（MinIO 等自建 S3 服务一般需要开启）
     */
    private boolean pathStyleAccess = true;

}
