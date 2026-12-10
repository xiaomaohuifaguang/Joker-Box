package com.cat.common.rocketmq;

import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.spring.core.RocketMQTemplate;

/**
 * RocketMQ 消息发送统一封装接口。
 * <p>
 * 特性：
 * <ul>
 *   <li>自动为逻辑 Topic 拼接 {@code cat.rocketmq.topic-prefix} 前缀（支持 {@code topic:tag} 语法）；</li>
 *   <li>自动将当前线程 MDC 中的 {@code traceId} 透传至消息头 {@code X-Trace-Id}，并可选携带业务 {@code KEYS} 方便控制台检索；</li>
 *   <li>在数据库写事务内发送消息时，务必通过 {@code TransactionUtils.afterCommit(...)} 延迟至事务提交后发送，避免消费端读到未提交或已回滚数据。</li>
 * </ul>
 */
public interface RocketMqService {

    /**
     * 为逻辑目标（支持 {@code topic} 或 {@code topic:tag}）拼接配置前缀
     *
     * @param destination 逻辑目标名（非空）
     * @return 带前缀的完整目标名
     */
    String makeDestination(String destination);

    /**
     * 同步发送普通消息
     */
    default SendResult syncSend(String destination, Object payload) {
        return syncSend(destination, payload, null);
    }

    /**
     * 同步发送普通消息并附加业务 Key（用于 RocketMQ 控制台按业务 ID 追溯）
     */
    SendResult syncSend(String destination, Object payload, String businessKey);

    /**
     * 同步发送普通消息（自定义超时时间）
     */
    SendResult syncSend(String destination, Object payload, String businessKey, long timeoutMs);

    /**
     * 同步发送顺序消息（同一 {@code hashKey} 路由至同一队列保证局部有序）
     */
    SendResult syncSendOrderly(String destination, Object payload, String hashKey, String businessKey);

    /**
     * 同步发送延迟消息（{@code delayLevel} 对应 RocketMQ 1~18 级延迟）
     */
    SendResult syncSendDelay(String destination, Object payload, String businessKey, int delayLevel);

    /**
     * 异步发送消息（{@code callback} 为 null 时内置默认日志兜底回调）
     */
    void asyncSend(String destination, Object payload, String businessKey, SendCallback callback);

    /**
     * 单向发送消息（不等待 Broker 确认，仅适用于允许少量丢失的非关键日志/埋点）
     */
    void sendOneWay(String destination, Object payload, String businessKey);

    /**
     * 获取底层原生 {@link RocketMQTemplate}（用于事务消息、批量发送等高级场景）
     */
    RocketMQTemplate getTemplate();

}
