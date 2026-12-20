package com.cat.common.nacos.discovery.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Nacos 服务注册与发现平台增强配置（前缀 {@code cat.nacos.discovery}）。
 * <p>
 * Nacos 服务端地址与注册总开关沿用原生 {@code spring.cloud.nacos.discovery.*} 配置；
 * 本配置类仅控制平台侧附加实例元数据（如启动时间、版本号与自定义灰度标签）的注入行为。
 * </p>
 */
@Data
@ConfigurationProperties(prefix = "cat.nacos.discovery")
public class NacosDiscoveryProperties {

    /**
     * 是否向 Nacos 实例 metadata 自动注入平台标准元信息（如 startup-time、version）
     */
    private boolean injectMetadata = true;

    /**
     * 可选服务版本号（非空时写入实例 metadata 的 {@code app-version} 字段，便于灰度路由与排障）
     */
    private String version;

    /**
     * 附加到 Nacos 实例的自定义元数据键值对（不会覆盖业务方通过原生配置显式指定的同名 Key）
     */
    private Map<String, String> metadata = new LinkedHashMap<>();

}
