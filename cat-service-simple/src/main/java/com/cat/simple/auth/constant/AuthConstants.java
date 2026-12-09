package com.cat.simple.auth.constant;

import java.util.regex.Pattern;

/**
 * 认证鉴权模块常量
 */
public final class AuthConstants {

    private AuthConstants() {
    }

    /**
     * Bearer Token 请求头前缀
     */
    public static final String BEARER_PREFIX = "Bearer ";

    /**
     * 账号格式：字母开头，4~20 位字母、数字或下划线
     */
    public static final Pattern ACCOUNT_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{3,19}$");

    /**
     * 密码格式：8~20 位可见 ASCII 字符（不含空白）
     */
    public static final Pattern PASSWORD_PATTERN = Pattern.compile("^[\\x21-\\x7E]{8,20}$");

}
