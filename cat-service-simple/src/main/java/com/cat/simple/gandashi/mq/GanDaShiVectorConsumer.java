package com.cat.simple.gandashi.mq;

import com.cat.common.opensearch.OpenSearchService;
import com.cat.common.rocketmq.listener.AbstractRocketMqListener;
import com.cat.simple.ai.langchain4j.vector.VectorService;
import com.cat.simple.gandashi.constant.GanDaShiConstants;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDocument;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 干大事帖子向量化 RocketMQ 消费者。
 * <p>
 * 自动通过 {@link AbstractRocketMqListener} 透传 {@code traceId} 并反序列化消息，
 * 调用 {@link VectorService} 生成正文向量后写入 OpenSearch {@code gan_da_shi} 索引。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "cat.rocketmq", name = "enabled", havingValue = "true", matchIfMissing = true)
@RocketMQMessageListener(
        topic = "${cat.rocketmq.topic-prefix:}${cat.gandashi.vector-topic:topic_ganDaShi_vector}",
        consumerGroup = "${cat.rocketmq.topic-prefix:}${cat.gandashi.vector-group:group_ganDaShi_vector}",
        consumeThreadNumber = 2,
        consumeThreadMax = 2
)
public class GanDaShiVectorConsumer extends AbstractRocketMqListener<GanDaShiPostDocument> {

    private final ObjectProvider<OpenSearchService> openSearchServiceProvider;
    private final VectorService vectorService;

    public GanDaShiVectorConsumer(ObjectProvider<OpenSearchService> openSearchServiceProvider,
                                  VectorService vectorService) {
        this.openSearchServiceProvider = openSearchServiceProvider;
        this.vectorService = vectorService;
    }

    @Override
    protected void handleMessage(GanDaShiPostDocument document, MessageExt rawMessage) {
        if (document == null || document.getId() == null) {
            log.warn("[GanDaShi-MQ] 收到无效帖子向量化消息，忽略处理");
            return;
        }
        OpenSearchService openSearchService = openSearchServiceProvider.getIfAvailable();
        if (openSearchService == null) {
            log.warn("[GanDaShi-MQ] OpenSearchService 未启用，跳过写入帖子向量索引 postId={}", document.getId());
            return;
        }
        if (StringUtils.hasText(document.getText())) {
            List<Float> vector = vectorService.vector(document.getText());
            document.setTextEmbeddings(vector);
        }

        boolean indexed = openSearchService.index(GanDaShiConstants.POST_INDEX, String.valueOf(document.getId()), document);
        if (indexed) {
            log.info("[GanDaShi-MQ] 帖子向量化落盘成功 postId={}", document.getId());
        } else {
            log.warn("[GanDaShi-MQ] 帖子向量化落盘未生效 postId={}", document.getId());
        }
    }

}
