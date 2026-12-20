package com.cat.common.nacos.config.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Nacos 动态配置中心平台增强配置（前缀 {@code cat.nacos.config}）。
 * <p>
 * Nacos 服务端连接、命名空间与 {@code spring.config.import} 沿用 Spring Cloud Alibaba 原生配置。
 * </p>
 */
@Data
@ConfigurationProperties(prefix = "cat.nacos.config")
public class NacosConfigProperties {

    /**
     * 动态配置刷新时是否记录变更的 Key 清单（仅打印 Key 名称，绝不输出敏感配置值）
     */
    private boolean logRefreshEvents = true;

}
