package com.cat.simple.auth.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 认证服务配置（JWT 密钥、有效期、多端登录上限等）
 */
@Data
@Component
@ConfigurationProperties(prefix = "cat.auth")
public class AuthProperties {

    /**
     * JWT HMAC-SHA256 密钥（Base64 编码，解码后至少 32 字节）
     */
    private String jwtSecret;

    /**
     * Token 有效期（秒），默认 7 天
     */
    private long tokenExpireSeconds = 7L * 24 * 3600;

    /**
     * 单账号最大同时在线设备数（超出时按 FIFO 淘汰最早登录的 Token）
     */
    private int maxLoginDevices = 3;

}
