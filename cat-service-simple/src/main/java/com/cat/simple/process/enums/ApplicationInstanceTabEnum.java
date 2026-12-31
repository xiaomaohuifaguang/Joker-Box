package com.cat.simple.process.enums;

import com.cat.common.exception.BaseBusinessException;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 申请中心·我的申请流程列表视角枚举
 */
@Getter
@AllArgsConstructor
public enum ApplicationInstanceTabEnum {

    DRAFT("draft", "草稿"),
    RUNNING("running", "审批中"),
    ALL("all", "全部");

    private final String code;
    private final String description;

    public static ApplicationInstanceTabEnum of(String code) {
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
     * 解析列表视角，空值采用缺省值，非法非空值直接报错
     */
    public static ApplicationInstanceTabEnum requireOrDefault(String code, ApplicationInstanceTabEnum defaultTab) {
        if (code == null || code.isBlank()) {
            return defaultTab;
        }
        ApplicationInstanceTabEnum parsed = of(code);
        if (parsed == null) {
            throw new BaseBusinessException("不支持的申请列表视角: " + code);
        }
        return parsed;
    }

}
