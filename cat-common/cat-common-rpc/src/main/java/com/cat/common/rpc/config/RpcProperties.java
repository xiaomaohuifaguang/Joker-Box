package com.cat.common.rpc.config;

import feign.Logger;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务间 RPC/HTTP 调用平台配置（前缀 {@code cat.rpc}），统一作用于 OpenFeign 与负载均衡 {@code RestClient}。
 */
@Data
@ConfigurationProperties(prefix = "cat.rpc")
public class RpcProperties {

    /**
     * 是否启用平台 RPC 透传与异常解码自动装配
     */
    private boolean enabled = true;

    /**
     * 是否自动向上游/下游服务透传链路追踪请求头（与 cat-common-web TraceIdFilter 对齐）
     */
    private boolean propagateTraceId = true;

    /**
     * 链路追踪请求头名称
     */
    private String traceIdHeader = "X-Trace-Id";

    /**
     * SLF4J MDC 中存放 TraceId 的 Key
     */
    private String traceIdMdcKey = "traceId";

    /**
     * 允许从当前 Servlet 请求上下文透传至下游服务的请求头白名单（大小写不敏感，自动剔除 hop-by-hop 危险头）
     */
    private List<String> propagateHeaders = new ArrayList<>(List.of("Authorization", "X-API-Key"));

    /**
     * OpenFeign 专属配置
     */
    private FeignProperties feign = new FeignProperties();

    @Data
    public static class FeignProperties {

        /**
         * OpenFeign 全局日志级别（默认 BASIC，仅记录方法、URL、状态码与耗时）
         */
        private Logger.Level logLevel = Logger.Level.BASIC;

        /**
         * 下游返回非 2xx 且响应体为标准 {@code HttpResult} JSON 时，是否自动解码为 {@code BaseBusinessException}
         */
        private boolean decodeHttpResultError = true;

    }

}
