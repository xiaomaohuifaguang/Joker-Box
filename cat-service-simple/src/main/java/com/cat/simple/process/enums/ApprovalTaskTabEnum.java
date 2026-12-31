package com.cat.simple.process.enums;

import com.cat.common.exception.BaseBusinessException;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 审批中心·运行时任务列表视角枚举
 */
@Getter
@AllArgsConstructor
public enum ApprovalTaskTabEnum {

    TODO("todo", "待审批"),
    TO_CLAIM("to_claim", "待认领"),
    DELEGATED("delegated", "我委派的");

    private final String code;
    private final String description;

    public static ApprovalTaskTabEnum of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String trimmed = code.trim();
        return Arrays.stream(values())
                .filter(e -> e.code.equals(trimmed))
                .findFirst()
                .orElse(null);
    }

    /**
     * 解析审批任务视角，空值采用缺省值，非法非空值直接报错
     */
    public static ApprovalTaskTabEnum requireOrDefault(String code, ApprovalTaskTabEnum defaultTab) {
        if (code == null || code.isBlank()) {
            return defaultTab;
        }
        ApprovalTaskTabEnum parsed = of(code);
        if (parsed == null) {
            throw new BaseBusinessException("不支持的审批任务视角: " + code);
        }
        return parsed;
    }

}
