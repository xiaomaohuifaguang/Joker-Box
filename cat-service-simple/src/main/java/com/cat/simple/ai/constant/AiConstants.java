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

    /**
     * 集群级单会话活跃任务互斥占位（Key 模板：ai:chat:session:active:{sessionId}，TTL：30 分钟）
     */
    public static final CacheKey CHAT_SESSION_ACTIVE = CacheKey.of("ai:chat:session:active", Duration.ofMinutes(30));

    /**
     * 用户跨会话活跃任务 Hash 索引（Key 模板：ai:chat:user:runs:{userId}，TTL：30 分钟）
     */
    public static final CacheKey CHAT_USER_RUNS = CacheKey.of("ai:chat:user:runs", Duration.ofMinutes(30));

    /**
     * 流式生成增量事件 Redis Stream（Key 模板：ai:chat:run:stream:{runId}，运行中 TTL：30 分钟，终态缩至 60 秒）
     */
    public static final CacheKey CHAT_RUN_STREAM = CacheKey.of("ai:chat:run:stream", Duration.ofMinutes(30));

    /**
     * 流式任务执行节点存活租约（Key 模板：ai:chat:run:lease:{runId}，默认 TTL：45 秒，每 15 秒续期）
     */
    public static final CacheKey CHAT_RUN_LEASE = CacheKey.of("ai:chat:run:lease", Duration.ofSeconds(45));

    /**
     * 发起模型调用前的 DbMemoryStore 记忆快照（Key 模板：ai:chat:run:mem-snapshot:{runId}，TTL：30 分钟）
     */
    public static final CacheKey CHAT_RUN_MEM_SNAPSHOT = CacheKey.of("ai:chat:run:mem-snapshot", Duration.ofMinutes(30));

    /**
     * 显式取消标记（Key 模板：ai:chat:run:cancelled:{runId}，TTL：5 分钟）
     */
    public static final CacheKey CHAT_RUN_CANCELLED = CacheKey.of("ai:chat:run:cancelled", Duration.ofMinutes(5));

    /**
     * 任务原子终态认领门闩（Key 模板：ai:chat:run:finalized:{runId}，TTL：30 分钟）
     */
    public static final CacheKey CHAT_RUN_FINALIZED = CacheKey.of("ai:chat:run:finalized", Duration.ofMinutes(30));

    /**
     * 主动停止后短留标记（Key 模板：ai:chat:run:stopped:{runId}，TTL：60 秒，供竞态重连识别 event: stopped）
     */
    public static final CacheKey CHAT_RUN_STOPPED = CacheKey.of("ai:chat:run:stopped", Duration.ofSeconds(60));

    /**
     * 跨节点停止广播 Topic 逻辑名（自动拼接 ${spring.application.name}: 前缀）
     */
    public static final String CHAT_RUN_CANCEL_TOPIC = "ai:chat:run:cancel";

    /**
     * LangChain4j InvocationParameters 键：当前登录用户（供工具执行器透传 SecurityContext）
     */
    public static final String INVOCATION_PARAM_LOGIN_USER = "loginUser";

    /**
     * LangChain4j InvocationParameters 键：链路追踪 ID（供工具执行器透传 MDC）
     */
    public static final String INVOCATION_PARAM_TRACE_ID = "traceId";

}
