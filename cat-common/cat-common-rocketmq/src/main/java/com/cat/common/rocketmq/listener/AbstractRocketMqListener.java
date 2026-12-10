package com.cat.common.rocketmq.listener;

import com.cat.common.rocketmq.config.RocketMqAutoConfiguration;
import com.cat.common.rocketmq.constant.RocketMqConstants;
import com.cat.common.rocketmq.exception.RocketMqException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.slf4j.MDC;
import org.springframework.core.ResolvableType;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

/**
 * 带链路追踪与统一时间反序列化能力的 RocketMQ 消费者基类。
 * <p>
 * 业务消费者继承本类并标注 {@code @RocketMQMessageListener} 即可自动获得：
 * <ol>
 *   <li>从消息头 {@code X-Trace-Id} 恢复 SLF4J MDC {@code traceId}（无上游标识时兜底使用 {@code msgId}），消费结束自动恢复原 MDC；</li>
 *   <li>基于统一 {@code ObjectMapper}（含 {@code JavaTimeModule} 与多格式时间兼容）将 UTF-8 JSON 消息体反序列化为泛型 {@code T}；</li>
 *   <li>消费异常自动记录结构化日志（含 topic / msgId / keys / reconsumeTimes / traceId）后原样抛出以触发 RocketMQ 重试。</li>
 * </ol>
 *
 * @param <T> 业务消息体类型
 */
@Slf4j
public abstract class AbstractRocketMqListener<T> implements RocketMQListener<MessageExt> {

    private final Class<T> payloadType;
    private final ObjectMapper objectMapper;

    @SuppressWarnings("unchecked")
    protected AbstractRocketMqListener() {
        Class<?> resolved = ResolvableType.forClass(getClass())
                .as(AbstractRocketMqListener.class)
                .getGeneric(0)
                .resolve();
        if (resolved == null) {
            throw new IllegalStateException("无法解析 RocketMQ 消费者泛型类型: " + getClass().getName());
        }
        this.payloadType = (Class<T>) resolved;
        this.objectMapper = RocketMqAutoConfiguration.createRocketMqObjectMapper();
    }

    protected AbstractRocketMqListener(Class<T> payloadType, ObjectMapper objectMapper) {
        this.payloadType = Objects.requireNonNull(payloadType, "payloadType 不能为空");
        this.objectMapper = objectMapper != null ? objectMapper : RocketMqAutoConfiguration.createRocketMqObjectMapper();
    }

    @Override
    public final void onMessage(MessageExt message) {
        if (message == null) {
            log.warn("[RocketMQ] 收到空消息对象，跳过消费");
            return;
        }
        String previousTraceId = MDC.get(RocketMqConstants.MDC_TRACE_ID_KEY);
        String traceId = resolveTraceId(message);
        MDC.put(RocketMqConstants.MDC_TRACE_ID_KEY, traceId);
        try {
            T payload = deserialize(message);
            handleMessage(payload, message);
        } catch (Throwable ex) {
            log.error("[RocketMQ] 消息消费失败 topic={}, msgId={}, keys={}, reconsumeTimes={}",
                    message.getTopic(), message.getMsgId(), message.getKeys(), message.getReconsumeTimes(), ex);
            throw ex;
        } finally {
            if (previousTraceId != null) {
                MDC.put(RocketMqConstants.MDC_TRACE_ID_KEY, previousTraceId);
            } else {
                MDC.remove(RocketMqConstants.MDC_TRACE_ID_KEY);
            }
        }
    }

    /**
     * 业务消费处理逻辑（抛出异常将交由 RocketMQ 客户端按策略重试）
     *
     * @param payload    反序列化后的业务消息体
     * @param rawMessage 原始 RocketMQ 消息（可读取 msgId、tags、keys、reconsumeTimes 等元信息）
     */
    protected abstract void handleMessage(T payload, MessageExt rawMessage);

    @SuppressWarnings("unchecked")
    private T deserialize(MessageExt message) {
        byte[] body = message.getBody();
        if (body == null || body.length == 0) {
            return null;
        }
        if (payloadType == byte[].class) {
            return (T) body;
        }
        if (payloadType == String.class) {
            return (T) new String(body, StandardCharsets.UTF_8);
        }
        try {
            return objectMapper.readValue(body, payloadType);
        } catch (IOException e) {
            throw new RocketMqException(
                    "RocketMQ 消息体反序列化失败 topic=" + message.getTopic() + ", msgId=" + message.getMsgId(), e);
        }
    }

    private String resolveTraceId(MessageExt message) {
        String incoming = message.getUserProperty(RocketMqConstants.TRACE_ID_HEADER);
        if (StringUtils.hasText(incoming)) {
            String trimmed = incoming.trim();
            if (RocketMqConstants.SAFE_TRACE_ID.matcher(trimmed).matches()) {
                return trimmed;
            }
        }
        String msgId = message.getMsgId();
        if (StringUtils.hasText(msgId) && RocketMqConstants.SAFE_TRACE_ID.matcher(msgId.trim()).matches()) {
            return msgId.trim();
        }
        return UUID.randomUUID().toString().replace("-", "");
    }

}
