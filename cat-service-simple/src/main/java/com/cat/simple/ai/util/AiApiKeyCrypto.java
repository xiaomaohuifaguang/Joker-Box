package com.cat.simple.ai.util;

import com.cat.simple.ai.config.AiProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * AI API Key 加解密与脱敏工具。
 * <p>
 * 保持与历史 {@code AES/CBC/PKCS5Padding}（16 字节零填充密钥与同源 IV）完全二进制兼容，
 * 确保可直接解密 {@code joker-box-dev} 既有渠道与模型密钥记录。
 */
@Component
@RequiredArgsConstructor
public class AiApiKeyCrypto {

    private static final String ALGORITHM = "AES";
    private static final String TRANSFORMATION = "AES/CBC/PKCS5Padding";

    private final AiProperties aiProperties;

    /**
     * 加密明文 API Key（null 或空白原样返回 null）
     */
    public String encrypt(String plainText) {
        if (!StringUtils.hasText(plainText)) {
            return null;
        }
        try {
            byte[] keyBytes = deriveKeyBytes(aiProperties.getAesKey());
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, ALGORITHM), new IvParameterSpec(keyBytes));
            byte[] encrypted = cipher.doFinal(plainText.trim().getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) {
            throw new IllegalStateException("AI API Key 加密失败", e);
        }
    }

    /**
     * 解密密文 API Key；兼容历史明文记录（无法 Base64/AES 解密时回退返回原值）
     */
    public String decrypt(String cipherText) {
        if (!StringUtils.hasText(cipherText)) {
            return null;
        }
        try {
            byte[] keyBytes = deriveKeyBytes(aiProperties.getAesKey());
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes, ALGORITHM), new IvParameterSpec(keyBytes));
            byte[] decrypted = cipher.doFinal(Base64.getDecoder().decode(cipherText));
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return cipherText;
        }
    }

    /**
     * 解密并脱敏展示（仅保留前 2 位与后 2 位，短密钥统一返回固定掩码，杜绝原密钥回传前端）
     */
    public String decryptAndMask(String cipherText) {
        String plain = decrypt(cipherText);
        return mask(plain);
    }

    /**
     * 脱敏明文 API Key
     */
    public static String mask(String plainText) {
        if (!StringUtils.hasText(plainText)) {
            return null;
        }
        String trimmed = plainText.trim();
        if (trimmed.length() <= 4) {
            return "****";
        }
        return trimmed.substring(0, 2) + "*".repeat(trimmed.length() - 4) + trimmed.substring(trimmed.length() - 2);
    }

    private static byte[] deriveKeyBytes(String key) {
        if (!StringUtils.hasText(key)) {
            throw new IllegalStateException("cat.ai.aes-key 不能为空");
        }
        byte[] keyBytes = key.getBytes(StandardCharsets.UTF_8);
        byte[] result = new byte[16];
        System.arraycopy(keyBytes, 0, result, 0, Math.min(keyBytes.length, 16));
        return result;
    }

}
