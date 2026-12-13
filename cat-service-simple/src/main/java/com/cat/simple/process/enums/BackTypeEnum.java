package com.cat.simple.process.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 节点驳回目标选择方式枚举
 */
@Getter
@AllArgsConstructor
public enum BackTypeEnum {

    PREV("prev", "上一任务节点"),
    SPECIFIC("specific", "驳回到指定节点"),
    CHOOSE("choose", "用户自选");

    private final String code;
    private final String name;

    public static BackTypeEnum of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(e -> e.code.equals(code))
                .findFirst()
                .orElse(null);
    }

}
