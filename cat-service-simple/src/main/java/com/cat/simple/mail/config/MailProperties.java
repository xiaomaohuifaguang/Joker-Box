package com.cat.simple.mail.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 邮件业务配置
 */
@Data
@Component
@ConfigurationProperties(prefix = "cat.mail")
public class MailProperties {

    /**
     * 发件人显示名称
     */
    private String fromName = "Joker-Box";

    /**
     * 邮箱验证码有效期（秒），默认 5 分钟
     */
    private long codeExpireSeconds = 300L;

    /**
     * 同一邮箱发送验证码冷却时间（秒），默认 60 秒
     */
    private long codeCooldownSeconds = 60L;

    /**
     * 验证码长度，默认 6 位
     */
    private int codeLength = 6;

}
