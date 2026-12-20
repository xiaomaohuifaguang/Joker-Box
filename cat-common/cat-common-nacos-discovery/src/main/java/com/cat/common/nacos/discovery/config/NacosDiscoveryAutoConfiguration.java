package com.cat.common.nacos.discovery.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Nacos 服务注册与发现自动配置（Servlet 与 WebFlux 服务通用）。
 * <p>
 * 仅在 {@code spring.cloud.nacos.discovery.enabled} 为 {@code true}（默认值）时激活元数据增强；
 * 在所有单例 Bean 完成属性绑定后、Web 容器启动触发 Nacos 实例注册前注入标准元数据，避免 BeanPostProcessor 提前初始化告警。
 * </p>
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(com.alibaba.cloud.nacos.NacosDiscoveryProperties.class)
@EnableConfigurationProperties(NacosDiscoveryProperties.class)
@ConditionalOnProperty(prefix = "spring.cloud.nacos.discovery", name = "enabled", havingValue = "true", matchIfMissing = true)
public class NacosDiscoveryAutoConfiguration {

    public static final String METADATA_STARTUP_TIME = "startup-time";
    public static final String METADATA_APP_VERSION = "app-version";

    private static final DateTimeFormatter STARTUP_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Bean
    @ConditionalOnMissingBean(name = "catNacosDiscoveryMetadataInitializer")
    @ConditionalOnProperty(prefix = "cat.nacos.discovery", name = "inject-metadata", havingValue = "true", matchIfMissing = true)
    public SmartInitializingSingleton catNacosDiscoveryMetadataInitializer(
            ObjectProvider<com.alibaba.cloud.nacos.NacosDiscoveryProperties> alibabaPropertiesProvider,
            NacosDiscoveryProperties catProperties) {
        return () -> {
            com.alibaba.cloud.nacos.NacosDiscoveryProperties alibabaProperties = alibabaPropertiesProvider.getIfAvailable();
            if (alibabaProperties != null) {
                enrichMetadata(alibabaProperties, catProperties);
            }
        };
    }

    static void enrichMetadata(com.alibaba.cloud.nacos.NacosDiscoveryProperties alibabaProperties,
                               NacosDiscoveryProperties catProperties) {
        Map<String, String> target = alibabaProperties.getMetadata();
        if (target == null) {
            target = new LinkedHashMap<>();
            alibabaProperties.setMetadata(target);
        }
        target.putIfAbsent(METADATA_STARTUP_TIME, LocalDateTime.now().format(STARTUP_TIME_FORMATTER));
        if (StringUtils.hasText(catProperties.getVersion())) {
            target.putIfAbsent(METADATA_APP_VERSION, catProperties.getVersion().trim());
        }
        if (catProperties.getMetadata() != null && !catProperties.getMetadata().isEmpty()) {
            for (Map.Entry<String, String> entry : catProperties.getMetadata().entrySet()) {
                if (StringUtils.hasText(entry.getKey()) && entry.getValue() != null) {
                    target.putIfAbsent(entry.getKey().trim(), entry.getValue());
                }
            }
        }
        log.debug("[NacosDiscovery] 已注入平台实例元数据: {}", target.keySet());
    }

}
