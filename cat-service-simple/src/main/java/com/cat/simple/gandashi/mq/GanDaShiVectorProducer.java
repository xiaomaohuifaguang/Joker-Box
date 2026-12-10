package com.cat.simple.gandashi.mq;

import com.cat.common.rocketmq.RocketMqService;
import com.cat.simple.gandashi.config.GanDaShiProperties;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDocument;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 干大事帖子向量化消息生产者。
 * <p>
 * 通过 {@link ObjectProvider} 可选注入 {@link RocketMqService}，未启用 RocketMQ 时安全降级跳过，不阻断发帖主链路。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GanDaShiVectorProducer {

    private final ObjectProvider<RocketMqService> rocketMqServiceProvider;
    private final GanDaShiProperties ganDaShiProperties;

    /**
     * 发送帖子向量化消息（务必在数据库事务提交后通过 {@code TransactionUtils.afterCommit} 触发）
     */
    public void send(GanDaShiPostDocument document) {
        if (document == null || document.getId() == null) {
            return;
        }
        RocketMqService rocketMqService = rocketMqServiceProvider.getIfAvailable();
        if (rocketMqService == null) {
            log.debug("[GanDaShi-MQ] RocketMqService 未启用，跳过发送帖子向量化消息 postId={}", document.getId());
            return;
        }
        try {
            rocketMqService.syncSend(ganDaShiProperties.getVectorTopic(), document, String.valueOf(document.getId()));
        } catch (Exception ex) {
            log.error("[GanDaShi-MQ] 发送帖子向量化消息失败 postId={}", document.getId(), ex);
        }
    }

}
