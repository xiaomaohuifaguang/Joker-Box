package com.cat.simple.gandashi.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 干大事论坛配置属性（前缀：{@code cat.gandashi}）
 */
@Data
@Component
@ConfigurationProperties(prefix = "cat.gandashi")
public class GanDaShiProperties {

    /**
     * 帖子向量化 RocketMQ 逻辑 Topic（自动拼接 {@code cat.rocketmq.topic-prefix}）
     */
    private String vectorTopic = "topic_ganDaShi_vector";

    /**
     * 帖子向量化 RocketMQ 逻辑消费者组（供 {@code @RocketMQMessageListener} 占位符读取，自动拼接 {@code cat.rocketmq.topic-prefix}）
     */
    private String vectorGroup = "group_ganDaShi_vector";

}
