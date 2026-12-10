package com.cat.simple.ai.enums;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * AI 对话消息角色枚举
 */
public enum ChatRole {

    @JsonProperty("system")
    SYSTEM,

    @JsonProperty("user")
    USER,

    @JsonProperty("assistant")
    ASSISTANT,

    @JsonProperty("tool")
    TOOL

}
