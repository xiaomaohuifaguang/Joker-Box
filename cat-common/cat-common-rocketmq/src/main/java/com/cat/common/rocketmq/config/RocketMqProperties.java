package com.cat.common.rocketmq.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * RocketMQ 公共增强配置属性（前缀：{@code cat.rocketmq}）。
 * <p>
 * 底层 NameServer、Producer Group 与重试参数沿用官方 {@code rocketmq.*} 配置，本类负责平台统一增强开关与命名空间前缀。
 */
@Data
@ConfigurationProperties(prefix = "cat.rocketmq")
public class RocketMqProperties {

    /**
     * 是否启用平台 RocketMQ 增强装配（默认 true；离线测试或未启用 MQ 的环境可设为 false）
     */
    private boolean enabled = true;

    /**
     * Topic 统一前缀（例如 {@code joker-box_dev_}，用于多环境或多服务共享集群隔离）
     */
    private String topicPrefix = "";

    /**
     * 默认消息发送超时时间（单位：毫秒，默认 5000ms）
     */
    private long defaultTimeoutMs = 5000L;

    /**
     * 发送消息时是否自动将 SLF4J MDC 中的 {@code traceId} 写入消息头 {@code X-Trace-Id}（默认 true）
     */
    private boolean propagateTraceId = true;

}
