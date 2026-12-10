package com.cat.simple.ai.enums;

import lombok.Getter;

import java.util.Arrays;

/**
 * AI 模型类型枚举
 */
@Getter
public enum ModelType {

    /**
     * 对话/推理模型
     */
    CHAT("CHAT", "对话模型"),

    /**
     * 文本向量化模型
     */
    EMBEDDING("EMBEDDING", "向量模型");

    private final String code;
    private final String desc;

    ModelType(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    public static ModelType of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(e -> e.code.equals(code.trim()))
                .findFirst()
                .orElse(null);
    }

}
