package com.cat.simple.mail.constant;

import com.cat.common.cache.CacheKey;

import java.time.Duration;
import java.util.regex.Pattern;

/**
 * 邮件模块常量
 */
public final class MailConstants {

    private MailConstants() {
    }

    /**
     * 邮箱格式正则
     */
    public static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    /**
     * 邮箱验证码缓存（默认 5 分钟，实际以 cat.mail.code-expire-seconds 为准）
     */
    public static final CacheKey MAIL_CODE = CacheKey.of("mail:code", Duration.ofMinutes(5));

    /**
     * 邮箱验证码发送冷却缓存（默认 60 秒，防刷）
     */
    public static final CacheKey MAIL_CODE_COOLDOWN = CacheKey.of("mail:code:cooldown", Duration.ofSeconds(60));

}
