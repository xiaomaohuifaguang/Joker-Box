package com.cat.simple.system.enums;

import com.cat.common.exception.BaseBusinessException;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 权限资源所属端枚举
 */
@Getter
@RequiredArgsConstructor
public enum PermissionScopeEnum {

    ADMIN("ADMIN", "后台管理端"),
    FRONT("FRONT", "前台应用端");

    private final String code;
    private final String label;

    /**
     * 按编码解析枚举（忽略首尾空白与大小写，非法值返回 null）
     */
    public static PermissionScopeEnum fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        for (PermissionScopeEnum value : values()) {
            if (value.code.equals(normalized)) {
                return value;
            }
        }
        return null;
    }

    /**
     * 强制解析所属端编码，非法时抛出业务异常
     */
    public static PermissionScopeEnum require(String code) {
        PermissionScopeEnum result = fromCode(code);
        if (result == null) {
            throw new BaseBusinessException("非法的所属端标识（仅支持 ADMIN/FRONT）");
        }
        return result;
    }

    /**
     * 空值时回退默认值，非空时按编码严格校验
     */
    public static PermissionScopeEnum requireOrDefault(String code, PermissionScopeEnum defaultValue) {
        return StringUtils.hasText(code) ? require(code) : defaultValue;
    }

}
