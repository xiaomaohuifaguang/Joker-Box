package com.cat.common.nacos.config.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.context.environment.EnvironmentChangeEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;

import java.util.Set;

/**
 * Nacos 动态配置中心自动配置。
 * <p>
 * 仅在 {@code spring.cloud.nacos.config.enabled=true}（默认）时激活刷新审计日志监听；
 * 刷新事件仅打印变更的 Key 名称，严禁打印配置值以防止密钥与口令泄露。
 * </p>
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(EnvironmentChangeEvent.class)
@EnableConfigurationProperties(NacosConfigProperties.class)
@ConditionalOnProperty(prefix = "spring.cloud.nacos.config", name = "enabled", havingValue = "true", matchIfMissing = true)
public class NacosConfigAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "catNacosConfigRefreshLogger")
    @ConditionalOnProperty(prefix = "cat.nacos.config", name = "log-refresh-events", havingValue = "true", matchIfMissing = true)
    public ApplicationListener<EnvironmentChangeEvent> catNacosConfigRefreshLogger() {
        return event -> {
            Set<String> keys = event.getKeys();
            if (keys != null && !keys.isEmpty()) {
                log.info("[NacosConfig] 检测到动态配置刷新，共 {} 项变更 Key: {}", keys.size(), keys);
            }
        };
    }

}
