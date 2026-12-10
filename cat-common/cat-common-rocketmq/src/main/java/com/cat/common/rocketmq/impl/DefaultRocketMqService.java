package com.cat.common.rocketmq.impl;

import com.cat.common.rocketmq.RocketMqService;
import com.cat.common.rocketmq.config.RocketMqProperties;
import com.cat.common.rocketmq.constant.RocketMqConstants;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.apache.rocketmq.spring.support.RocketMQHeaders;
import org.slf4j.MDC;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.util.StringUtils;

import java.util.Objects;

/**
 * 基于 {@link RocketMQTemplate} 的默认 {@link RocketMqService} 实现
 */
@Slf4j
public class DefaultRocketMqService implements RocketMqService {

    private final RocketMQTemplate rocketMQTemplate;
    private final String topicPrefix;
    private final long defaultTimeoutMs;
    private final boolean propagateTraceId;

    public DefaultRocketMqService(RocketMQTemplate rocketMQTemplate, RocketMqProperties properties) {
        this.rocketMQTemplate = Objects.requireNonNull(rocketMQTemplate, "RocketMQTemplate 不能为空");
        RocketMqProperties props = properties == null ? new RocketMqProperties() : properties;
        this.topicPrefix = props.getTopicPrefix() != null ? props.getTopicPrefix().trim() : "";
        this.defaultTimeoutMs = Math.max(500L, props.getDefaultTimeoutMs());
        this.propagateTraceId = props.isPropagateTraceId();
    }

    @Override
    public String makeDestination(String destination) {
        if (!StringUtils.hasText(destination)) {
            throw new IllegalArgumentException("RocketMQ 目标 Topic 不能为空");
        }
        String trimmed = destination.trim();
        if (topicPrefix.isEmpty() || trimmed.startsWith(topicPrefix)) {
            return trimmed;
        }
        return topicPrefix + trimmed;
    }

    @Override
    public SendResult syncSend(String destination, Object payload, String businessKey) {
        return syncSend(destination, payload, businessKey, defaultTimeoutMs);
    }

    @Override
    public SendResult syncSend(String destination, Object payload, String businessKey, long timeoutMs) {
        String fullDest = makeDestination(destination);
        Message<Object> message = buildMessage(payload, businessKey);
        SendResult result = rocketMQTemplate.syncSend(fullDest, message, resolveTimeout(timeoutMs));
        logSendResult(fullDest, businessKey, result);
        return result;
    }

    @Override
    public SendResult syncSendOrderly(String destination, Object payload, String hashKey, String businessKey) {
        if (!StringUtils.hasText(hashKey)) {
            throw new IllegalArgumentException("顺序消息 hashKey 不能为空");
        }
        String fullDest = makeDestination(destination);
        Message<Object> message = buildMessage(payload, businessKey);
        SendResult result = rocketMQTemplate.syncSendOrderly(fullDest, message, hashKey.trim(), defaultTimeoutMs);
        logSendResult(fullDest, businessKey, result);
        return result;
    }

    @Override
    public SendResult syncSendDelay(String destination, Object payload, String businessKey, int delayLevel) {
        if (delayLevel < 1) {
            throw new IllegalArgumentException("延迟消息 delayLevel 必须大于等于 1");
        }
        String fullDest = makeDestination(destination);
        Message<Object> message = buildMessage(payload, businessKey);
        SendResult result = rocketMQTemplate.syncSend(fullDest, message, defaultTimeoutMs, delayLevel);
        logSendResult(fullDest, businessKey, result);
        return result;
    }

    @Override
    public void asyncSend(String destination, Object payload, String businessKey, SendCallback callback) {
        String fullDest = makeDestination(destination);
        Message<Object> message = buildMessage(payload, businessKey);
        String callerTraceId = MDC.get(RocketMqConstants.MDC_TRACE_ID_KEY);
        SendCallback effectiveCallback = callback != null ? callback : new LoggingSendCallback(fullDest, businessKey, callerTraceId);
        rocketMQTemplate.asyncSend(fullDest, message, effectiveCallback, defaultTimeoutMs);
    }

    @Override
    public void sendOneWay(String destination, Object payload, String businessKey) {
        String fullDest = makeDestination(destination);
        Message<Object> message = buildMessage(payload, businessKey);
        rocketMQTemplate.sendOneWay(fullDest, message);
    }

    @Override
    public RocketMQTemplate getTemplate() {
        return rocketMQTemplate;
    }

    private Message<Object> buildMessage(Object payload, String businessKey) {
        Objects.requireNonNull(payload, "RocketMQ 消息体不能为空");
        MessageBuilder<Object> builder = MessageBuilder.withPayload(payload);
        if (StringUtils.hasText(businessKey)) {
            builder.setHeader(RocketMQHeaders.KEYS, businessKey.trim());
        }
        if (propagateTraceId) {
            String traceId = MDC.get(RocketMqConstants.MDC_TRACE_ID_KEY);
            if (StringUtils.hasText(traceId) && RocketMqConstants.SAFE_TRACE_ID.matcher(traceId.trim()).matches()) {
                builder.setHeader(RocketMqConstants.TRACE_ID_HEADER, traceId.trim());
            }
        }
        return builder.build();
    }

    private long resolveTimeout(long timeoutMs) {
        return timeoutMs > 0 ? timeoutMs : defaultTimeoutMs;
    }

    private void logSendResult(String destination, String businessKey, SendResult result) {
        if (result == null || result.getSendStatus() != SendStatus.SEND_OK) {
            log.warn("[RocketMQ] 消息发送状态异常 destination={}, key={}, status={}",
                    destination, businessKey, result == null ? "null" : result.getSendStatus());
        } else {
            log.debug("[RocketMQ] 消息发送成功 destination={}, key={}, msgId={}",
                    destination, businessKey, result.getMsgId());
        }
    }

    private record LoggingSendCallback(String destination, String businessKey, String traceId) implements SendCallback {

        @Override
        public void onSuccess(SendResult sendResult) {
            runWithTraceId(() -> log.debug("[RocketMQ] 异步消息发送成功 destination={}, key={}, msgId={}",
                    destination, businessKey, sendResult == null ? null : sendResult.getMsgId()));
        }

        @Override
        public void onException(Throwable e) {
            runWithTraceId(() -> log.error("[RocketMQ] 异步消息发送失败 destination={}, key={}", destination, businessKey, e));
        }

        private void runWithTraceId(Runnable action) {
            String previous = MDC.get(RocketMqConstants.MDC_TRACE_ID_KEY);
            try {
                if (StringUtils.hasText(traceId)) {
                    MDC.put(RocketMqConstants.MDC_TRACE_ID_KEY, traceId);
                }
                action.run();
            } finally {
                if (previous != null) {
                    MDC.put(RocketMqConstants.MDC_TRACE_ID_KEY, previous);
                } else {
                    MDC.remove(RocketMqConstants.MDC_TRACE_ID_KEY);
                }
            }
        }
    }

}
