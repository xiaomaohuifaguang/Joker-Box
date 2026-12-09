package com.cat.common.cache.config;

import com.cat.common.cache.CacheService;
import com.cat.common.cache.impl.RedisCacheService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializer;

/**
 * 缓存自动配置
 */
@AutoConfiguration(
        before = RedisAutoConfiguration.class,
        beforeName = {
                "org.redisson.spring.starter.RedissonAutoConfiguration",
                "org.redisson.spring.starter.RedissonAutoConfigurationV2",
                "org.redisson.spring.starter.RedissonAutoConfigurationV4"
        }
)
@ConditionalOnClass(RedisOperations.class)
@EnableConfigurationProperties(CacheProperties.class)
public class CacheAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "redisTemplate")
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);

        GenericJackson2JsonRedisSerializer jsonSerializer = new GenericJackson2JsonRedisSerializer();
        jsonSerializer.configure(objectMapper -> objectMapper.registerModule(new JavaTimeModule()));

        template.setKeySerializer(RedisSerializer.string());
        template.setHashKeySerializer(RedisSerializer.string());
        template.setValueSerializer(jsonSerializer);
        template.setHashValueSerializer(jsonSerializer);
        template.afterPropertiesSet();
        return template;
    }

    @Bean
    @ConditionalOnMissingBean(CacheService.class)
    public CacheService cacheService(RedisTemplate<String, Object> redisTemplate,
                                     ObjectProvider<ObjectMapper> objectMapperProvider,
                                     ObjectProvider<RedissonClient> redissonClientProvider,
                                     CacheProperties cacheProperties,
                                     @Value("${spring.application.name:}") String applicationName) {
        ObjectMapper objectMapper = objectMapperProvider.getIfAvailable(() -> {
            ObjectMapper fallback = new ObjectMapper();
            fallback.registerModule(new JavaTimeModule());
            return fallback;
        });
        return new RedisCacheService(
                redisTemplate,
                objectMapper,
                redissonClientProvider.getIfAvailable(),
                applicationName,
                cacheProperties
        );
    }

}
