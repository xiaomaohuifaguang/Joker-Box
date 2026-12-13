package com.cat.simple.process.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 流程实例状态枚举（落库 {@code cat_process_instance.process_status}）
 */
@Getter
@AllArgsConstructor
public enum ProcessStatusEnum {

    DRAFT("0", "草稿"),
    ACTIVE("1", "审批中"),
    COMPLETED("10", "已完成"),
    TERMINATED("11", "已终止"),
    SUSPENDED("20", "已挂起");

    private final String status;
    private final String description;

    public static ProcessStatusEnum of(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(e -> e.status.equals(status))
                .findFirst()
                .orElse(null);
    }

}
