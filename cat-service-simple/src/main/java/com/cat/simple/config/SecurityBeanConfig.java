package com.cat.simple.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 服务级密码编码器配置：暂沿用原有 SHA-256 加密方式（与历史数据及旧服务保持一致），
 * 通过 Spring Security {@link PasswordEncoder} 抽象隔离，后续可随时平滑替换。
 */
@Configuration
public class SecurityBeanConfig {

    private static final String SHA256_SALT = "516ed4e4c54da9069088d83fd35f34d3";

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new PasswordEncoder() {
            @Override
            public String encode(CharSequence rawPassword) {
                if (rawPassword == null) {
                    throw new IllegalArgumentException("rawPassword cannot be null");
                }
                return sha256(rawPassword.toString());
            }

            @Override
            public boolean matches(CharSequence rawPassword, String encodedPassword) {
                if (rawPassword == null || encodedPassword == null) {
                    return false;
                }
                String hash = sha256(rawPassword.toString());
                return MessageDigest.isEqual(
                        hash.toLowerCase().getBytes(StandardCharsets.UTF_8),
                        encodedPassword.toLowerCase().getBytes(StandardCharsets.UTF_8)
                );
            }
        };
    }

    private static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(SHA256_SALT.getBytes(StandardCharsets.UTF_8));
            byte[] encodedHash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(encodedHash.length * 2);
            for (byte b : encodedHash) {
                String h = Integer.toHexString(0xff & b);
                if (h.length() == 1) {
                    hex.append('0');
                }
                hex.append(h);
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

}
