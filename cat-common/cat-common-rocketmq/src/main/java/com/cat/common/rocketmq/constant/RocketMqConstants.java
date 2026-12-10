package com.cat.common.rocketmq.constant;

import java.util.regex.Pattern;

/**
 * RocketMQ 公共常量定义
 */
public final class RocketMqConstants {

    private RocketMqConstants() {
    }

    /**
     * 消息头中的链路追踪键名（与 cat-common-web 的 TraceIdFilter 保持一致）
     */
    public static final String TRACE_ID_HEADER = "X-Trace-Id";

    /**
     * SLF4J MDC 中的链路追踪键名
     */
    public static final String MDC_TRACE_ID_KEY = "traceId";

    /**
     * 合法 traceId 字符集校验（1~64 位安全字符，防止日志注入）
     */
    public static final Pattern SAFE_TRACE_ID = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

}
