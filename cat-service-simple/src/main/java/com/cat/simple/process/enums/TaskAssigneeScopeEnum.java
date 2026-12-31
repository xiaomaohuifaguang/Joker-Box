package com.cat.simple.process.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 任务转办/委派选人范围枚举
 */
@Getter
@AllArgsConstructor
public enum TaskAssigneeScopeEnum {

    ALL("all", "不限范围"),
    SAME_ORG("same_org", "同部门及下级子部门"),
    CANDIDATE_POOL("candidate_pool", "当前节点候选范围"),
    SPECIFIED("specified", "指定范围");

    private final String code;
    private final String description;

    public static TaskAssigneeScopeEnum of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim();
        return Arrays.stream(values())
                .filter(e -> e.code.equals(normalized))
                .findFirst()
                .orElse(null);
    }

    /**
     * 解析选人范围，未配置时缺省为 {@link #ALL}
     */
    public static TaskAssigneeScopeEnum orDefault(String code) {
        TaskAssigneeScopeEnum parsed = of(code);
        return parsed == null ? ALL : parsed;
    }

}
