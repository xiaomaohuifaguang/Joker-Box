package com.cat.simple.process.enums;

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

    private final String code;
    private final String name;

    /**
     * 按分类编码解析枚举，不匹配返回 {@code null}
     */
    public static ProcessCategoryEnum of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(e -> e.code.equals(code))
                .findFirst()
                .orElse(null);
    }

}
