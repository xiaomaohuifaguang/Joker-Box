package com.cat.simple.process.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 会签/多实例节点被退回时的重审粒度策略枚举
 */
@Getter
@AllArgsConstructor
public enum MultiInstanceBackPolicyEnum {

    RE_APPROVE_ALL("re_approve_all", "全员重审"),
    SKIP_APPROVED("skip_approved", "已通过免重审");

    private final String code;
    private final String description;

    public static MultiInstanceBackPolicyEnum of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(e -> e.code.equals(code))
                .findFirst()
                .orElse(null);
    }

}
