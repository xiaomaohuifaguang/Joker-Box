package com.cat.simple.process.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 审批人分配策略枚举，对应画布 {@code userTask.data.assigneeStrategy} 与 BPMN {@code <flowable:assigneeStrategy>}
 */
@Getter
@AllArgsConstructor
public enum AssigneeStrategyEnum {

    APPLICANT_SELF("applicant_self", "申请人本人"),
    SPECIFIED("specified", "指定候选范围"),
    RANDOM("random", "候选范围随机抽取"),
    PREV_CHOOSE("prev_choose", "上一节点办理人指定");

    private final String code;
    private final String description;

    public static AssigneeStrategyEnum of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim();
        return Arrays.stream(values())
                .filter(e -> e.code.equals(normalized))
                .findFirst()
                .orElse(null);
    }

    /** 是否依赖候选池（用户/角色/部门/预留用户组） */
    public boolean requiresCandidatePool() {
        return this != APPLICANT_SELF;
    }

    /** 校验当前分配策略与审批办理模式是否构成合法正交组合（单一真源） */
    public boolean supports(ApprovalModeEnum mode) {
        if (mode == null) {
            return false;
        }
        return switch (this) {
            case APPLICANT_SELF -> mode == ApprovalModeEnum.SINGLE;
            case SPECIFIED -> true;
            case RANDOM, PREV_CHOOSE -> mode == ApprovalModeEnum.SINGLE || mode.isMultiInstance();
        };
    }

}
