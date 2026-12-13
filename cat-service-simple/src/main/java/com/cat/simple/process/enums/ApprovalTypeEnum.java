package com.cat.simple.process.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 用户任务审批类型枚举，对应 BPMN 扩展元素 {@code <flowable:approvalType>}
 */
@Getter
@AllArgsConstructor
public enum ApprovalTypeEnum {

    APPLICANT_SELF(0, "申请人自审"),
    COUNTERSIGN(1, "会签"),
    OR_SIGN(2, "或签"),
    RANDOM(3, "随机1人"),
    CLAIM(4, "认领"),
    RANDOM_COUNTERSIGN(5, "随机多人会签"),
    RANDOM_OR_SIGN(6, "随机多人或签"),
    CHOOSE(7, "上一节点选择1人"),
    CHOOSE_COUNTERSIGN(8, "上一节点选择多人会签"),
    CHOOSE_OR_SIGN(9, "上一节点选择多人或签");

    private final int code;
    private final String description;

    public static ApprovalTypeEnum of(int code) {
        return Arrays.stream(values())
                .filter(e -> e.code == code)
                .findFirst()
                .orElse(null);
    }

    public static ApprovalTypeEnum of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        try {
            return of(Integer.parseInt(code.trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 是否为会签类多实例 */
    public boolean isCountersign() {
        return this == COUNTERSIGN || this == RANDOM_COUNTERSIGN || this == CHOOSE_COUNTERSIGN;
    }

    /** 是否为或签类多实例 */
    public boolean isOrSign() {
        return this == OR_SIGN || this == RANDOM_OR_SIGN || this == CHOOSE_OR_SIGN;
    }

    /** 是否为多实例审批节点 */
    public boolean isMultiInstance() {
        return isCountersign() || isOrSign();
    }

    /** 是否由上一节点办理人指定候选审批人 */
    public boolean isChoose() {
        return this == CHOOSE || this == CHOOSE_COUNTERSIGN || this == CHOOSE_OR_SIGN;
    }

    /** 是否为随机抽取类审批 */
    public boolean isRandom() {
        return this == RANDOM || this == RANDOM_COUNTERSIGN || this == RANDOM_OR_SIGN;
    }

    /** 是否为多选（上一节点可选择多人） */
    public boolean isChooseMultiple() {
        return this == CHOOSE_COUNTERSIGN || this == CHOOSE_OR_SIGN;
    }

}
