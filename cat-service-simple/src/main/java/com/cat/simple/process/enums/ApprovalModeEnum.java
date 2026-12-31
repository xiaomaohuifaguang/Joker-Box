package com.cat.simple.process.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 审批办理模式枚举，对应画布 {@code userTask.data.approvalMode} 与 BPMN {@code <flowable:approvalMode>}
 */
@Getter
@AllArgsConstructor
public enum ApprovalModeEnum {

    SINGLE("single", "单人审批"),
    CLAIM("claim", "候选池认领"),
    COUNTERSIGN("countersign", "并行会签"),
    SEQUENTIAL_COUNTERSIGN("sequential_countersign", "顺序会签"),
    OR_SIGN("or_sign", "并行或签");

    private final String code;
    private final String description;

    public static ApprovalModeEnum of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim();
        return Arrays.stream(values())
                .filter(e -> e.code.equals(normalized))
                .findFirst()
                .orElse(null);
    }

    /** 是否为会签类多实例（含并行会签与顺序会签） */
    public boolean isCountersign() {
        return this == COUNTERSIGN || this == SEQUENTIAL_COUNTERSIGN;
    }

    /** 是否为或签类多实例 */
    public boolean isOrSign() {
        return this == OR_SIGN;
    }

    /** 是否为多实例审批模式 */
    public boolean isMultiInstance() {
        return this == COUNTERSIGN || this == SEQUENTIAL_COUNTERSIGN || this == OR_SIGN;
    }

    /** 是否支持配置通过率 passRate（顺序会签固定全员 100% 依次通过，不开放 passRate） */
    public boolean supportsPassRate() {
        return this == COUNTERSIGN;
    }

}
