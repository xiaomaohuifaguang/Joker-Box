package com.cat.common.ratelimit.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * 限流 Key 段规范化工具：
 * <ul>
 *   <li>清洗空白与控制字符，避免 Redis Key 分隔符污染与日志注入；</li>
 *   <li>超长动态值自动转为固定长度 SHA-256 摘要，防止恶意超长输入制造 Redis 大 Key。</li>
 * </ul>
 */
public final class KeySanitizer {

    private static final int MAX_SEGMENT_LENGTH = 64;
    private static final Pattern SAFE_CHARS = Pattern.compile("^[A-Za-z0-9._:@/-]+$");

    private KeySanitizer() {
    }

    /**
     * 规范化规则名称或主体标识段（空串或 null 返回 {@code fallback}）
     */
    public static String sanitize(String raw, String fallback) {
        if (raw == null) {
            return fallback;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return fallback;
        }
        if (trimmed.length() <= MAX_SEGMENT_LENGTH && SAFE_CHARS.matcher(trimmed).matches()) {
            return trimmed;
        }
        return "h:" + sha256Hex(trimmed);
    }

    /**
     * 规范化服务前缀（去首尾空白并确保以 {@code :} 结尾）
     */
    public static String normalizePrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            return "";
        }
        String trimmed = prefix.trim();
        return trimmed.endsWith(":") ? trimmed : trimmed + ":";
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            // 截断前 16 字节（128 bit = 32 个十六进制字符），在限流键空间内碰撞概率可忽略且节省 Redis 内存
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JDK 缺少 SHA-256 算法", e);
        }
    }

}
