package com.cat.common.rocketmq.listener;

import com.cat.common.rocketmq.constant.RocketMqConstants;
import com.cat.common.rocketmq.exception.RocketMqException;
import lombok.Data;
import org.apache.rocketmq.common.message.MessageExt;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * AbstractRocketMqListener L1 单元测试
 */
@DisplayName("AbstractRocketMqListener 消费者基类单元测试")
class AbstractRocketMqListenerTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    @DisplayName("应从 X-Trace-Id 恢复 MDC、反序列化含 LocalDateTime 的 JSON 并在结束后恢复原 MDC")
    void shouldRestoreTraceIdDeserializePayloadAndCleanMdc() {
        MDC.put(RocketMqConstants.MDC_TRACE_ID_KEY, "outer-trace");
        AtomicReference<String> observedTrace = new AtomicReference<>();
        AtomicReference<SampleEvent> observedEvent = new AtomicReference<>();

        SampleEventListener listener = new SampleEventListener(observedTrace, observedEvent);

        MessageExt msg = new MessageExt();
        msg.setTopic("joker-box_dev_demo");
        msg.setMsgId("MSG_001");
        msg.setKeys("biz-1");
        msg.putUserProperty(RocketMqConstants.TRACE_ID_HEADER, "req-trace-999");
        msg.setBody("{\"id\":\"1\",\"createTime\":\"2026-05-24 12:30:00\",\"extra\":true}"
                .getBytes(StandardCharsets.UTF_8));

        listener.onMessage(msg);

        assertThat(observedTrace.get()).isEqualTo("req-trace-999");
        assertThat(observedEvent.get().getId()).isEqualTo("1");
        assertThat(observedEvent.get().getCreateTime()).isEqualTo(LocalDateTime.of(2026, 5, 24, 12, 30, 0));
        assertThat(MDC.get(RocketMqConstants.MDC_TRACE_ID_KEY)).isEqualTo("outer-trace");
    }

    @Test
    @DisplayName("无 X-Trace-Id 时应回退使用 msgId，非法消息体应抛 RocketMqException，业务异常应原样重抛触发重试")
    void shouldFallbackToMsgIdAndPropagateErrors() {
        AtomicReference<String> observedTrace = new AtomicReference<>();
        StringListener stringListener = new StringListener(observedTrace);

        // null 消息安全跳过
        stringListener.onMessage(null);

        // 缺少 traceId -> 兜底使用 msgId
        MessageExt textMsg = new MessageExt();
        textMsg.setMsgId("MSG_FALLBACK_1");
        textMsg.setBody("plain-text".getBytes(StandardCharsets.UTF_8));
        stringListener.onMessage(textMsg);
        assertThat(observedTrace.get()).isEqualTo("MSG_FALLBACK_1");
        assertThat(MDC.get(RocketMqConstants.MDC_TRACE_ID_KEY)).isNull();

        // 非法 JSON 抛 RocketMqException
        SampleEventListener jsonListener = new SampleEventListener(new AtomicReference<>(), new AtomicReference<>());
        MessageExt badJson = new MessageExt();
        badJson.setTopic("t");
        badJson.setMsgId("m");
        badJson.setBody("{broken".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> jsonListener.onMessage(badJson))
                .isInstanceOf(RocketMqException.class);
        assertThat(MDC.get(RocketMqConstants.MDC_TRACE_ID_KEY)).isNull();

        // 业务异常原样重抛以触发 RocketMQ 重试
        AbstractRocketMqListener<String> failingListener = new AbstractRocketMqListener<>(String.class, null) {
            @Override
            protected void handleMessage(String payload, MessageExt rawMessage) {
                throw new IllegalStateException("downstream unavailable");
            }
        };
        assertThatThrownBy(() -> failingListener.onMessage(textMsg))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("downstream unavailable");
        assertThat(MDC.get(RocketMqConstants.MDC_TRACE_ID_KEY)).isNull();
    }

    @Data
    static class SampleEvent {
        private String id;
        private LocalDateTime createTime;
    }

    static class SampleEventListener extends AbstractRocketMqListener<SampleEvent> {
        private final AtomicReference<String> traceHolder;
        private final AtomicReference<SampleEvent> eventHolder;

        SampleEventListener(AtomicReference<String> traceHolder, AtomicReference<SampleEvent> eventHolder) {
            this.traceHolder = traceHolder;
            this.eventHolder = eventHolder;
        }

        @Override
        protected void handleMessage(SampleEvent payload, MessageExt rawMessage) {
            traceHolder.set(MDC.get(RocketMqConstants.MDC_TRACE_ID_KEY));
            eventHolder.set(payload);
        }
    }

    static class StringListener extends AbstractRocketMqListener<String> {
        private final AtomicReference<String> traceHolder;

        StringListener(AtomicReference<String> traceHolder) {
            this.traceHolder = traceHolder;
        }

        @Override
        protected void handleMessage(String payload, MessageExt rawMessage) {
            traceHolder.set(MDC.get(RocketMqConstants.MDC_TRACE_ID_KEY));
        }
    }

}
