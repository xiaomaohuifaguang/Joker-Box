package com.cat.simple.ai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * AI 领域配置属性（前缀：{@code cat.ai}）
 */
@Data
@Component
@ConfigurationProperties(prefix = "cat.ai")
public class AiProperties {

    /**
     * 渠道/模型 API Key 对称加密密钥（需与历史库已加密数据保持一致；生产环境通过环境变量注入）
     */
    private String aesKey = "joker-box-aes-key";

    /**
     * 渠道连通性测试与远端模型拉取 HTTP 超时时间（毫秒，默认 15 秒）
     */
    private long channelProbeTimeoutMs = 15_000L;

    /**
     * LangChain4j 是否打印请求/响应日志（默认 false，开发环境可按需开启）
     */
    private boolean logModelRequests = false;

    /**
     * AI 技能命令工具工作目录（仅允许相对路径在此目录内执行）
     */
    private String workspace = System.getProperty("java.io.tmpdir") + "/joker-box-ai-workspace";

    /**
     * 是否向大模型开放本地工作区命令执行工具（默认 true，生产环境可按需关闭）
     */
    private boolean commandToolEnabled = true;

    /**
     * 上游大模型 HTTP 单次请求超时时间（毫秒，默认 10 分钟，覆盖同步与流式模型）
     */
    private long modelTimeoutMs = 600_000L;

    /**
     * SSE 流式对话连接总超时时间（毫秒，默认 20 分钟，与 MinerU 解析超时对齐）
     */
    private long sseTimeoutMs = 1_200_000L;

    /**
     * SSE 流式对话心跳保活发送间隔（毫秒，默认 15 秒；小于等于 0 时关闭定时心跳）
     */
    private long sseHeartbeatIntervalMs = 15_000L;

    /**
     * 会话记忆窗口最大消息条数（默认 30 条）
     */
    private int maxMemoryMessages = 30;

    /**
     * 单次对话最大工具调用轮次（默认 10 轮）
     */
    private int maxToolCallingRoundTrips = 10;

    /**
     * QA 问答向量化 RocketMQ 逻辑 Topic（自动拼接 {@code cat.rocketmq.topic-prefix}）
     */
    private String qaVectorTopic = "topic_qa_vector";

    /**
     * QA 问答向量化 RocketMQ 逻辑消费者组（供 {@code @RocketMQMessageListener} 占位符读取，自动拼接 {@code cat.rocketmq.topic-prefix}）
     */
    private String qaVectorGroup = "group_qa_vector";

    /**
     * MinerU 文档解析服务客户端配置
     */
    private MinerUProperties mineru = new MinerUProperties();

    /**
     * MinerU 文档解析远端服务配置
     */
    @Data
    public static class MinerUProperties {

        /**
         * MinerU 服务根地址（如 {@code http://127.0.0.1:8000}）
         */
        private String url = "http://127.0.0.1:8000";

        /**
         * 连接超时时间（毫秒，默认 5 秒）
         */
        private long connectTimeoutMs = 5_000L;

        /**
         * 读取超时时间（毫秒，默认 20 分钟，大文档解析耗时较长）
         */
        private long readTimeoutMs = 1_200_000L;

        /**
         * 默认解析后端引擎（默认 pipeline）
         */
        private String backend = "pipeline";

    }

}
