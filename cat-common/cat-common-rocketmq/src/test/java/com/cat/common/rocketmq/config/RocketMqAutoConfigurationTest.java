package com.cat.common.rocketmq.config;

import com.cat.common.rocketmq.RocketMqService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.apache.rocketmq.spring.support.RocketMQMessageConverter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.messaging.converter.CompositeMessageConverter;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * RocketMqAutoConfiguration L1 离线自动装配测试
 */
@DisplayName("RocketMqAutoConfiguration 自动装配单元测试")
class RocketMqAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RocketMqAutoConfiguration.class));

    @Test
    @DisplayName("cat.rocketmq.enabled=false 或缺少 RocketMQTemplate 时应安全退避不报错")
    void shouldBackOffWhenDisabledOrMissingTemplate() {
        contextRunner
                .withPropertyValues("cat.rocketmq.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(RocketMqService.class);
                    assertThat(context).doesNotHaveBean("catRocketMqConverterCustomizer");
                });

        contextRunner
                .run(context -> assertThat(context).doesNotHaveBean(RocketMqService.class));
    }

    @Test
    @DisplayName("存在 RocketMQTemplate 与 RocketMQMessageConverter 时应装配 RocketMqService 并增强时间序列化")
    void shouldRegisterServiceAndEnhanceMessageConverter() throws Exception {
        RocketMQMessageConverter converter = new RocketMQMessageConverter();

        contextRunner
                .withBean(RocketMQTemplate.class, () -> mock(RocketMQTemplate.class))
                .withBean(RocketMQMessageConverter.class, () -> converter)
                .withPropertyValues("cat.rocketmq.topic-prefix=joker-box_dev_")
                .run(context -> {
                    assertThat(context).hasSingleBean(RocketMqService.class);
                    assertThat(context.getBean(RocketMqService.class).makeDestination("qa"))
                            .isEqualTo("joker-box_dev_qa");
                });

        // 验证内部 MappingJackson2MessageConverter 已具备 LocalDateTime 序列化能力
        CompositeMessageConverter composite = (CompositeMessageConverter) converter.getMessageConverter();
        MappingJackson2MessageConverter jacksonConverter = composite.getConverters().stream()
                .filter(MappingJackson2MessageConverter.class::isInstance)
                .map(MappingJackson2MessageConverter.class::cast)
                .findFirst()
                .orElseThrow();

        ObjectMapper om = jacksonConverter.getObjectMapper();
        TimePayload payload = new TimePayload();
        payload.setCreateTime(LocalDateTime.of(2026, 5, 24, 21, 30, 0));
        String json = om.writeValueAsString(payload);
        assertThat(json).contains("\"createTime\":\"2026-05-24 21:30:00\"");

        TimePayload fromIso = om.readValue("{\"createTime\":\"2026-05-24T21:30:00.500\"}", TimePayload.class);
        assertThat(fromIso.getCreateTime()).isEqualTo(LocalDateTime.of(2026, 5, 24, 21, 30, 0, 500_000_000));
        TimePayload fromEpoch = om.readValue("{\"createTime\":1700000000000}", TimePayload.class);
        assertThat(fromEpoch.getCreateTime()).isNotNull();
    }

    static class TimePayload {
        private LocalDateTime createTime;

        public LocalDateTime getCreateTime() {
            return createTime;
        }

        public void setCreateTime(LocalDateTime createTime) {
            this.createTime = createTime;
        }
    }

}
