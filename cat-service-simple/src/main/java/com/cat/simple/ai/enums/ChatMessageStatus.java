package com.cat.simple.ai.enums;

/**
 * AI 对话消息状态枚举
 */
public enum ChatMessageStatus {

    /**
     * 流式生成中（预落库占位状态）
     */
    STREAMING,

    /**
     * 已完整生成并落盘
     */
    COMPLETED,

    /**
     * 生成失败（超时、上游异常或节点重启中断）
     */
    FAILED,

    /**
     * 已由用户主动停止（流内终结语义，按定稿口径不落库保留）
     */
    STOPPED

}
