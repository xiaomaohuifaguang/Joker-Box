package com.cat.simple.system.enums;

import com.cat.common.exception.BaseBusinessException;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Locale;

/**
 * 权限资源节点类型枚举
 */
@Getter
@RequiredArgsConstructor
public enum PermissionTypeEnum {

    DIR("DIR", "目录"),
    MENU("MENU", "菜单页"),
    ROUTE("ROUTE", "非菜单路由"),
    ACTION("ACTION", "操作");

    private final String code;
    private final String label;

    /**
     * 按编码解析枚举（忽略首尾空白与大小写，非法值返回 null）
     */
    public static PermissionTypeEnum fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        for (PermissionTypeEnum value : values()) {
            if (value.code.equals(normalized)) {
                return value;
            }
        }
        return null;
    }

    /**
     * 强制解析节点类型编码，非法时抛出业务异常
     */
    public static PermissionTypeEnum require(String code) {
        PermissionTypeEnum result = fromCode(code);
        if (result == null) {
            throw new BaseBusinessException("非法的节点类型（仅支持 DIR/MENU/ROUTE/ACTION）");
        }
        return result;
    }

}
