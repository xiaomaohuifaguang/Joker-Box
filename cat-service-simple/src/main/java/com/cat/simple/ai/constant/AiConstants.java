package com.cat.simple.ai.constant;

import com.cat.common.cache.CacheKey;

import java.time.Duration;

/**
 * AI 模块常量与缓存 Key 定义
 */
public final class AiConstants {

    private AiConstants() {
    }

    /**
     * 虚拟“自定义模型”渠道 ID（哨兵值，不与真实自增主键冲突）
     */
    public static final Integer VIRTUAL_CUSTOM_CHANNEL_ID = -1;

    /**
     * 虚拟“自定义模型”渠道展示名称
     */
    public static final String VIRTUAL_CUSTOM_CHANNEL_NAME = "自定义模型";

    /**
     * 默认系统级提示词主键（历史表约定的默认系统提示词 ID）
     */
    public static final Integer DEFAULT_SYSTEM_PROMPT_ID = -1;

    /**
     * OpenSearch QA 问答向量化逻辑索引名
     */
    public static final String QA_INDEX = "qa";

    /**
     * 默认模型配置缓存（按模型类型缓存密态模型聚合对象，Key 模板：ai:model:default:{type}，TTL：1 小时）
     */
    public static final CacheKey DEFAULT_MODEL = CacheKey.of("ai:model:default", Duration.ofHours(1));

    /**
     * 对话记忆 Redis 缓存（按 sessionId 存储 LangChain4j 序列化消息 JSON，Key 模板：ai:chat:memory:{sessionId}，TTL：30 分钟）
     */
    public static final CacheKey CHAT_MEMORY = CacheKey.of("ai:chat:memory", Duration.ofMinutes(30));

}
