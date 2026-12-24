package com.cat.simple.process.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 并行/包容网关活跃分支下的退回粒度策略枚举
 */
@Getter
@AllArgsConstructor
public enum ParallelBackPolicyEnum {

    COLLAPSE_ALL("collapse_all", "撤销全部分支并收敛"),
    CURRENT_BRANCH_ONLY("current_branch_only", "仅退回当前分支"),
    FORBID_IN_PARALLEL("forbid_in_parallel", "并行进行中禁止退回");

    private final String code;
    private final String description;

    public static ParallelBackPolicyEnum of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(e -> e.code.equals(code))
                .findFirst()
                .orElse(null);
    }

}
