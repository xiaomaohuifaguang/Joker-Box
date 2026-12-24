package com.cat.simple.process.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 驳回目标重提后的流转策略枚举
 */
@Getter
@AllArgsConstructor
public enum BackReturnStrategyEnum {

    NORMAL("normal", "按原流程重走"),
    DIRECT_RETURN("direct_return", "修改后直返驳回节点"),
    CHOOSE_ON_BACK("choose_on_back", "驳回时动态选择");

    private final String code;
    private final String description;

    public static BackReturnStrategyEnum of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(e -> e.code.equals(code))
                .findFirst()
                .orElse(null);
    }

}
