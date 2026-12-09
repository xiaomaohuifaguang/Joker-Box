package com.cat.simple.auth.util;

import com.cat.simple.auth.config.AuthProperties;
import com.cat.simple.auth.constant.AuthConstants;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.UUID;

/**
 * JWT 令牌签发与解析组件（仅载荷 userId 与 username，不携带任何密码哈希）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtTokenProvider {

    private static final String CLAIM_USER_ID = "userId";
    private static final String CLAIM_USERNAME = "username";

    private final AuthProperties authProperties;

    private SecretKey secretKey;

    @PostConstruct
    public void init() {
        String secret = authProperties.getJwtSecret();
        if (!StringUtils.hasText(secret)) {
            throw new IllegalStateException("cat.auth.jwt-secret 不能为空，请在配置文件中配置 Base64 编码的 HMAC-SHA256 密钥");
        }
        byte[] keyBytes = Decoders.BASE64.decode(secret.trim());
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
    }

    /**
     * 签发 JWT 并返回令牌、唯一标识 jti 及过期时间戳（ms）
     *
     * @param userId        用户 ID
     * @param username      登录账号
     * @param expireSeconds 过期时间（秒，必须大于 0）
     */
    public IssuedToken createToken(Integer userId, String username, long expireSeconds) {
        if (expireSeconds <= 0) {
            throw new IllegalArgumentException("tokenExpireSeconds 必须大于 0");
        }
        long nowMillis = System.currentTimeMillis();
        String jti = UUID.randomUUID().toString();
        long expireAtMillis = nowMillis + expireSeconds * 1000L;

        String token = Jwts.builder()
                .id(jti)
                .subject(String.valueOf(userId))
                .claim(CLAIM_USER_ID, userId)
                .claim(CLAIM_USERNAME, username)
                .issuedAt(new Date(nowMillis))
                .expiration(new Date(expireAtMillis))
                .signWith(secretKey)
                .compact();
        return new IssuedToken(token, jti, expireAtMillis);
    }

    /**
     * 解析并验签 JWT；非法或过期时返回 {@code null}
     */
    public JwtPayload parseToken(String rawToken) {
        String token = stripBearerPrefix(rawToken);
        if (!StringUtils.hasText(token)) {
            return null;
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            Integer userId = parseUserId(claims.get(CLAIM_USER_ID));
            String username = claims.get(CLAIM_USERNAME, String.class);
            return new JwtPayload(userId, username, claims.getId(), claims.getExpiration());
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("JWT 解析或验签失败: {}", e.getMessage());
            return null;
        }
    }

    private Integer parseUserId(Object raw) {
        if (raw instanceof Number number) {
            return number.intValue();
        }
        if (raw instanceof String str && StringUtils.hasText(str)) {
            return Integer.valueOf(str.trim());
        }
        return null;
    }

    /**
     * 判断 JWT 签名与有效期是否有效
     */
    public boolean isTokenValid(String rawToken) {
        return parseToken(rawToken) != null;
    }

    /**
     * 剥离可能携带的 Bearer 前缀（忽略大小写）
     */
    public String stripBearerPrefix(String rawToken) {
        if (!StringUtils.hasText(rawToken)) {
            return null;
        }
        String trimmed = rawToken.trim();
        if (trimmed.length() > AuthConstants.BEARER_PREFIX.length()
                && trimmed.regionMatches(true, 0, AuthConstants.BEARER_PREFIX, 0, AuthConstants.BEARER_PREFIX.length())) {
            return trimmed.substring(AuthConstants.BEARER_PREFIX.length()).trim();
        }
        return trimmed;
    }

    /**
     * JWT 签发结果
     */
    public record IssuedToken(String token, String jti, long expireAtMillis) {
    }

    /**
     * JWT 标准解析结果
     */
    public record JwtPayload(Integer userId, String username, String jti, Date expiration) {
    }

}
