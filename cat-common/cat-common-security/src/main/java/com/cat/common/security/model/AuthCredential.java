package com.cat.common.security.model;

/**
 * 统一请求认证凭证（支持 Authorization: Bearer Token 与 X-API-Key）
 *
 * @param type  凭证类型
 * @param value 凭证值（Bearer 场景下已自动去除 "Bearer " 前缀）
 */
public record AuthCredential(Type type, String value) {

    public enum Type {
        BEARER_TOKEN,
        API_KEY
    }

    public static AuthCredential bearerToken(String token) {
        return new AuthCredential(Type.BEARER_TOKEN, token);
    }

    public static AuthCredential apiKey(String apiKey) {
        return new AuthCredential(Type.API_KEY, apiKey);
    }

}
