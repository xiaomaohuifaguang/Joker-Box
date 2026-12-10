package com.cat.common.rocketmq.config;

import com.cat.common.rocketmq.RocketMqService;
import com.cat.common.rocketmq.impl.DefaultRocketMqService;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateDeserializer;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateSerializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalTimeSerializer;
import org.apache.rocketmq.spring.autoconfigure.RocketMQAutoConfiguration;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.apache.rocketmq.spring.support.RocketMQMessageConverter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.messaging.converter.CompositeMessageConverter;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * RocketMQ 公共增强自动配置。
 * <p>
 * 位于官方 {@link RocketMQAutoConfiguration} 之后生效：
 * <ul>
 *   <li>当配置了 {@code rocketmq.name-server} 且容器内存在 {@link RocketMQTemplate} 时，自动装配 {@link RocketMqService}；</li>
 *   <li>自动增强 {@link RocketMQMessageConverter} 内部的 Jackson 序列化器，统一支持 {@link LocalDateTime} 等 Java 8 时间类型；</li>
 *   <li>当未配置 NameServer 或显式设置 {@code cat.rocketmq.enabled=false} 时自动退避，保证离线测试零报错。</li>
 * </ul>
 */
@AutoConfiguration(after = RocketMQAutoConfiguration.class)
@ConditionalOnClass(RocketMQTemplate.class)
@EnableConfigurationProperties(RocketMqProperties.class)
@ConditionalOnProperty(prefix = "cat.rocketmq", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RocketMqAutoConfiguration {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");

    @Bean
    @ConditionalOnBean(RocketMQTemplate.class)
    @ConditionalOnMissingBean(RocketMqService.class)
    public RocketMqService rocketMqService(RocketMQTemplate rocketMQTemplate, RocketMqProperties properties) {
        return new DefaultRocketMqService(rocketMQTemplate, properties);
    }

    /**
     * 增强官方 {@link RocketMQMessageConverter} 中的 Jackson 转换器，避免发送/消费含 {@link LocalDateTime} 的消息报错
     */
    @Bean
    @ConditionalOnMissingBean(name = "catRocketMqConverterCustomizer")
    public SmartInitializingSingleton catRocketMqConverterCustomizer(
            ObjectProvider<RocketMQMessageConverter> converterProvider) {
        return () -> {
            RocketMQMessageConverter mqConverter = converterProvider.getIfAvailable();
            if (mqConverter == null) {
                return;
            }
            enhanceMessageConverter(mqConverter.getMessageConverter());
        };
    }

    /**
     * 构建 RocketMQ 专用 {@link ObjectMapper}：统一 {@code yyyy-MM-dd HH:mm:ss} 序列化，兼容多格式时间反序列化与未知字段忽略
     */
    public static ObjectMapper createRocketMqObjectMapper() {
        ObjectMapper om = new ObjectMapper();
        om.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        om.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        om.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        om.registerModule(buildJavaTimeModule());
        return om;
    }

    static void enhanceMessageConverter(MessageConverter converter) {
        if (converter instanceof MappingJackson2MessageConverter jacksonConverter) {
            jacksonConverter.setObjectMapper(createRocketMqObjectMapper());
            return;
        }
        if (converter instanceof CompositeMessageConverter composite) {
            for (MessageConverter child : composite.getConverters()) {
                if (child instanceof MappingJackson2MessageConverter jacksonConverter) {
                    jacksonConverter.setObjectMapper(createRocketMqObjectMapper());
                }
            }
        }
    }

    private static JavaTimeModule buildJavaTimeModule() {
        JavaTimeModule timeModule = new JavaTimeModule();
        timeModule.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(DATE_TIME_FORMATTER));
        timeModule.addDeserializer(LocalDateTime.class, new TolerantLocalDateTimeDeserializer());
        timeModule.addSerializer(LocalDate.class, new LocalDateSerializer(DATE_FORMATTER));
        timeModule.addDeserializer(LocalDate.class, new LocalDateDeserializer(DATE_FORMATTER));
        timeModule.addSerializer(LocalTime.class, new LocalTimeSerializer(TIME_FORMATTER));
        timeModule.addDeserializer(LocalTime.class, new LocalTimeDeserializer(TIME_FORMATTER));
        return timeModule;
    }

    /**
     * 兼容多格式反序列化 {@link LocalDateTime}（空格格式、ISO-8601 与毫秒时间戳）
     */
    private static final class TolerantLocalDateTimeDeserializer extends JsonDeserializer<LocalDateTime> {

        @Override
        public LocalDateTime deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
            if (p.currentToken().isNumeric()) {
                return LocalDateTime.ofInstant(Instant.ofEpochMilli(p.getLongValue()), ZoneId.systemDefault());
            }
            String text = p.getText();
            if (!StringUtils.hasText(text)) {
                return null;
            }
            String trimmed = text.trim();
            if (trimmed.contains("T")) {
                return LocalDateTime.parse(trimmed, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            }
            return LocalDateTime.parse(trimmed, DATE_TIME_FORMATTER);
        }

    }

}
