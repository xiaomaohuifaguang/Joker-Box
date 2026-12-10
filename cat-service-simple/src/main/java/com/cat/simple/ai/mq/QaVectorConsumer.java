package com.cat.simple.ai.mq;

import com.cat.common.opensearch.OpenSearchService;
import com.cat.common.rocketmq.listener.AbstractRocketMqListener;
import com.cat.simple.ai.constant.AiConstants;
import com.cat.simple.ai.langchain4j.vector.VectorService;
import com.cat.simple.ai.model.entity.QaVectorMessage;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * QA 问答向量化 RocketMQ 消费者。
 * <p>
 * 仅在 {@code cat.rocketmq.enabled=true} 时注册；通过 {@link AbstractRocketMqListener} 自动透传 {@code traceId}
 * 并完成 JSON 反序列化，随后调用 {@link VectorService} 生成问答向量并写入 OpenSearch {@code qa} 索引。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "cat.rocketmq", name = "enabled", havingValue = "true", matchIfMissing = true)
@RocketMQMessageListener(
        topic = "${cat.rocketmq.topic-prefix:}${cat.ai.qa-vector-topic:topic_qa_vector}",
        consumerGroup = "${cat.rocketmq.topic-prefix:}${cat.ai.qa-vector-group:group_qa_vector}",
        consumeThreadNumber = 2,
        consumeThreadMax = 2
)
public class QaVectorConsumer extends AbstractRocketMqListener<QaVectorMessage> {

    private final ObjectProvider<OpenSearchService> openSearchServiceProvider;
    private final VectorService vectorService;

    public QaVectorConsumer(ObjectProvider<OpenSearchService> openSearchServiceProvider,
                            VectorService vectorService) {
        this.openSearchServiceProvider = openSearchServiceProvider;
        this.vectorService = vectorService;
    }

    @Override
    protected void handleMessage(QaVectorMessage message, MessageExt rawMessage) {
        if (message == null || !StringUtils.hasText(message.getId())) {
            log.warn("[QA-MQ] 收到无效 QA 向量化消息，忽略处理");
            return;
        }
        OpenSearchService openSearchService = openSearchServiceProvider.getIfAvailable();
        if (openSearchService == null) {
            log.warn("[QA-MQ] OpenSearchService 未启用，跳过写入 QA 向量索引 id={}", message.getId());
            return;
        }
        if (StringUtils.hasText(message.getQuestion())) {
            message.setQuestionEmbeddings(vectorService.vector(message.getQuestion()));
        }
        if (StringUtils.hasText(message.getAnswer())) {
            message.setAnswerEmbeddings(vectorService.vector(message.getAnswer()));
        }

        boolean indexed = openSearchService.index(AiConstants.QA_INDEX, message.getId(), message);
        if (indexed) {
            log.info("[QA-MQ] QA 向量化落盘成功 sessionId={}, questionMessageId={}, answerMessageId={}",
                    message.getSessionId(), message.getQuestionMessageId(), message.getAnswerMessageId());
        } else {
            log.warn("[QA-MQ] QA 向量化落盘未生效 sessionId={}, questionMessageId={}, answerMessageId={}",
                    message.getSessionId(), message.getQuestionMessageId(), message.getAnswerMessageId());
        }
    }

}
