package com.cat.common.rocketmq.impl;

import com.cat.common.rocketmq.config.RocketMqProperties;
import com.cat.common.rocketmq.constant.RocketMqConstants;
import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.apache.rocketmq.spring.support.RocketMQHeaders;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.messaging.Message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DefaultRocketMqService L1 单元测试
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DefaultRocketMqService 发送服务单元测试")
class DefaultRocketMqServiceTest {

    @Mock
    private RocketMQTemplate rocketMQTemplate;

    private DefaultRocketMqService service;

    @BeforeEach
    void setUp() {
        RocketMqProperties props = new RocketMqProperties();
        props.setTopicPrefix("joker-box_dev_");
        props.setDefaultTimeoutMs(3000L);
        props.setPropagateTraceId(true);
        service = new DefaultRocketMqService(rocketMQTemplate, props);
    }

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    @DisplayName("目标 Topic 拼接应支持前缀幂等与 topic:tag 语法，空白应报错")
    void makeDestinationShouldPrependPrefixIdempotently() {
        assertThat(service.makeDestination("topic_qa_vector")).isEqualTo("joker-box_dev_topic_qa_vector");
        assertThat(service.makeDestination("topic_qa_vector:create")).isEqualTo("joker-box_dev_topic_qa_vector:create");
        assertThat(service.makeDestination("joker-box_dev_topic_qa_vector")).isEqualTo("joker-box_dev_topic_qa_vector");
        assertThat(service.getTemplate()).isSameAs(rocketMQTemplate);

        assertThatThrownBy(() -> service.makeDestination("  "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Topic");
    }

    @Test
    @DisplayName("同步发送应自动透传合法 X-Trace-Id 与业务 KEYS，拒绝空消息体")
    @SuppressWarnings("unchecked")
    void syncSendShouldAttachTraceIdAndBusinessKeyHeaders() {
        MDC.put(RocketMqConstants.MDC_TRACE_ID_KEY, "trace-abc_123");
        SendResult okResult = new SendResult();
        okResult.setSendStatus(SendStatus.SEND_OK);
        okResult.setMsgId("msg-1");
        when(rocketMQTemplate.syncSend(eq("joker-box_dev_order"), any(Message.class), eq(3000L)))
                .thenReturn(okResult);

        SendResult result = service.syncSend("order", "payload-1", "ord-1001");
        assertThat(result.getMsgId()).isEqualTo("msg-1");

        ArgumentCaptor<Message<?>> msgCaptor = ArgumentCaptor.forClass(Message.class);
        verify(rocketMQTemplate).syncSend(eq("joker-box_dev_order"), msgCaptor.capture(), eq(3000L));
        assertThat(msgCaptor.getValue().getHeaders().get(RocketMQHeaders.KEYS)).isEqualTo("ord-1001");
        assertThat(msgCaptor.getValue().getHeaders().get(RocketMqConstants.TRACE_ID_HEADER)).isEqualTo("trace-abc_123");

        // 非法含换行符 traceId 不应写入消息头
        MDC.put(RocketMqConstants.MDC_TRACE_ID_KEY, "bad\r\ntrace");
        when(rocketMQTemplate.syncSend(eq("joker-box_dev_order"), any(Message.class), eq(8000L)))
                .thenReturn(null);
        service.syncSend("order", "payload-2", null, 8000L);
        verify(rocketMQTemplate).syncSend(eq("joker-box_dev_order"), msgCaptor.capture(), eq(8000L));
        assertThat(msgCaptor.getValue().getHeaders()).doesNotContainKey(RocketMqConstants.TRACE_ID_HEADER);

        assertThatThrownBy(() -> service.syncSend("order", null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("顺序消息、延迟消息、异步消息（含默认回调）与单向消息均应校验参数并正确委派")
    void orderlyDelayAsyncAndOneWayShouldValidateAndDelegate() {
        MDC.put(RocketMqConstants.MDC_TRACE_ID_KEY, "trace-async");
        SendResult ok = new SendResult();
        ok.setSendStatus(SendStatus.SEND_OK);
        when(rocketMQTemplate.syncSendOrderly(eq("joker-box_dev_t1"), any(Message.class), eq("user-1"), eq(3000L)))
                .thenReturn(ok);
        when(rocketMQTemplate.syncSend(eq("joker-box_dev_t1"), any(Message.class), eq(3000L), eq(3)))
                .thenReturn(ok);

        assertThat(service.syncSendOrderly("t1", "p", "user-1", "k1")).isSameAs(ok);
        assertThat(service.syncSendDelay("t1", "p", "k1", 3)).isSameAs(ok);

        assertThatThrownBy(() -> service.syncSendOrderly("t1", "p", " ", "k1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.syncSendDelay("t1", "p", "k1", 0))
                .isInstanceOf(IllegalArgumentException.class);

        // 异步发送（null callback 使用默认 LoggingSendCallback 并校验其回调执行安全）
        service.asyncSend("t1", "p", "k1", null);
        ArgumentCaptor<SendCallback> cbCaptor = ArgumentCaptor.forClass(SendCallback.class);
        verify(rocketMQTemplate).asyncSend(eq("joker-box_dev_t1"), any(Message.class), cbCaptor.capture(), anyLong());
        MDC.put(RocketMqConstants.MDC_TRACE_ID_KEY, "other-thread-trace");
        cbCaptor.getValue().onSuccess(ok);
        cbCaptor.getValue().onException(new RuntimeException("broker busy"));
        assertThat(MDC.get(RocketMqConstants.MDC_TRACE_ID_KEY)).isEqualTo("other-thread-trace");

        // 自定义 callback 原样透传
        SendCallback customCb = mock(SendCallback.class);
        service.asyncSend("t1", "p", "k1", customCb);
        verify(rocketMQTemplate).asyncSend(eq("joker-box_dev_t1"), any(Message.class), eq(customCb), eq(3000L));

        // 单向发送
        service.sendOneWay("t1", "p", "k1");
        verify(rocketMQTemplate).sendOneWay(eq("joker-box_dev_t1"), any(Message.class));
    }

}
