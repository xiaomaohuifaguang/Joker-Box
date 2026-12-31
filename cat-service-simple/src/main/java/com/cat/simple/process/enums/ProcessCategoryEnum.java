package com.cat.simple.process.enums;

import com.cat.common.exception.BaseBusinessException;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 流程分类枚举
 */
@Getter
@AllArgsConstructor
public enum ProcessCategoryEnum {

    DEFAULT("default", "默认分类"),
    OA("oa", "OA");

    private static final String APPLICATION_PERM_PREFIX = "process:application:";
    private static final String APPROVAL_PERM_PREFIX = "process:approval:";

    private final String code;
    private final String name;

    /**
     * 按分类编码解析枚举，不匹配返回 {@code null}
     */
    public static ProcessCategoryEnum of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String trimmed = code.trim();
        return Arrays.stream(values())
                .filter(e -> e.code.equals(trimmed))
                .findFirst()
                .orElse(null);
    }

    /**
     * 严格解析流程分类编码，缺失或非法时抛出业务异常
     */
    public static ProcessCategoryEnum require(String code) {
        if (code == null || code.isBlank()) {
            throw new BaseBusinessException("流程分类不能为空");
        }
        ProcessCategoryEnum parsed = of(code);
        if (parsed == null) {
            throw new BaseBusinessException("流程分类不合法: " + code);
        }
        return parsed;
    }

    /**
     * 按分类编码解析展示名称（未知编码兜底返回原值，空值返回 {@code null}）
     */
    public static String nameOf(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        ProcessCategoryEnum parsed = of(code);
        return parsed == null ? code.trim() : parsed.name;
    }

    /**
     * 申请中心菜单分类权限码（对应 {@code cat_permission.code}）
     */
    public String applicationPermissionCode() {
        return APPLICATION_PERM_PREFIX + code;
    }

    /**
     * 审批中心菜单分类权限码（对应 {@code cat_permission.code}）
     */
    public String approvalPermissionCode() {
        return APPROVAL_PERM_PREFIX + code;
    }

}
