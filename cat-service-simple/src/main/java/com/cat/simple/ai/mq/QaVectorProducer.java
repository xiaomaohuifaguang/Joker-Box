package com.cat.simple.ai.mq;

import com.cat.common.rocketmq.RocketMqService;
import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.model.entity.QaVectorMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * QA 问答向量化消息生产者。
 * <p>
 * 通过 {@link ObjectProvider} 可选注入 {@link RocketMqService}：当 RocketMQ 未启用（如离线单测或局部降级环境）时记录日志并安全跳过，
 * 避免影响主对话链路。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QaVectorProducer {

    private final ObjectProvider<RocketMqService> rocketMqServiceProvider;
    private final AiProperties aiProperties;

    /**
     * 发送 QA 问答消息至向量化 Topic（建议在数据库事务提交后调用）
     */
    public void send(QaVectorMessage message) {
        if (message == null) {
            return;
        }
        RocketMqService rocketMqService = rocketMqServiceProvider.getIfAvailable();
        if (rocketMqService == null) {
            log.debug("[QA-MQ] RocketMqService 未启用，跳过发送 QA 向量化消息 sessionId={}, id={}",
                    message.getSessionId(), message.getId());
            return;
        }
        try {
            rocketMqService.syncSend(aiProperties.getQaVectorTopic(), message, message.getId());
        } catch (Exception ex) {
            log.error("[QA-MQ] 发送 QA 向量化消息失败 sessionId={}, id={}",
                    message.getSessionId(), message.getId(), ex);
        }
    }

}
