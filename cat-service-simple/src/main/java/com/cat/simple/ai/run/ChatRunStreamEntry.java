package com.cat.simple.ai.run;

/**
 * Redis Stream 读取结果条目（含单调递增的 Stream Entry ID 与事件载荷）
 */
public record ChatRunStreamEntry(String entryId, ChatRunEvent event) {
}
