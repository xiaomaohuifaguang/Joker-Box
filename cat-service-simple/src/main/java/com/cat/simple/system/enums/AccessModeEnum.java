package com.cat.simple.system.enums;

import com.cat.common.exception.BaseBusinessException;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 权限资源访问策略枚举
 */
@Getter
@RequiredArgsConstructor
public enum AccessModeEnum {

    ROLE("ROLE", "按角色授权"),
    LOGIN("LOGIN", "已登录放行"),
    PUBLIC("PUBLIC", "匿名公开");

    private final String code;
    private final String label;

    /**
     * 按编码解析枚举（忽略首尾空白与大小写，非法值返回 null）
     */
    public static AccessModeEnum fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        for (AccessModeEnum value : values()) {
            if (value.code.equals(normalized)) {
                return value;
            }
        }
        return null;
    }

    /**
     * 强制解析访问策略编码，非法时抛出业务异常
     */
    public static AccessModeEnum require(String code) {
        AccessModeEnum result = fromCode(code);
        if (result == null) {
            throw new BaseBusinessException("非法的访问策略（仅支持 ROLE/LOGIN/PUBLIC）");
        }
        return result;
    }

    /**
     * 空值时回退默认值，非空时按编码严格校验
     */
    public static AccessModeEnum requireOrDefault(String code, AccessModeEnum defaultValue) {
        return StringUtils.hasText(code) ? require(code) : defaultValue;
    }

}
