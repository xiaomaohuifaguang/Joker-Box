package com.cat.common.cache;

import java.time.Duration;

/**
 * 缓存 Key 规范（将 key 前缀与默认过期时间绑定管理）
 *
 * @param prefix 缓存 Key 前缀（如 "org:tree"、"login:user"）
 * @param ttl    默认过期时间（业务侧必须指定正数有限 TTL，禁止写入永不过期 Key）
 */
public record CacheKey(String prefix, Duration ttl) {

    public CacheKey {
        if (prefix == null || prefix.isBlank()) {
            throw new IllegalArgumentException("CacheKey prefix must not be blank");
        }
        if (ttl != null && (ttl.isNegative() || ttl.isZero())) {
            throw new IllegalArgumentException("CacheKey ttl must be positive or null");
        }
    }

    public static CacheKey of(String prefix, Duration ttl) {
        return new CacheKey(prefix, ttl);
    }

    /**
     * 拼接完整业务 Key（支持无参固定 Key 和多参动态 Key，如 "login:user" + 1001 -> "login:user:1001"）
     */
    public String key(Object... args) {
        if (args == null || args.length == 0) {
            return prefix;
        }
        StringBuilder sb = new StringBuilder(prefix);
        for (Object arg : args) {
            if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != ':') {
                sb.append(':');
            }
            sb.append(arg);
        }
        return sb.toString();
    }


}
