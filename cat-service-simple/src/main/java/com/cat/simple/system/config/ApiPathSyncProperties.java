package com.cat.simple.system.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * API 路径自动扫描同步配置
 */
@Data
@Component
@ConfigurationProperties(prefix = "cat.api-path-sync")
public class ApiPathSyncProperties {

    /**
     * 是否在服务启动就绪后自动全量同步当前服务的 API 路径（默认关闭，按需开启）
     */
    private boolean enabled = false;

    /**
     * 允许扫描的 Controller 基础包前缀列表
     */
    private List<String> basePackages = new ArrayList<>(List.of("com.cat"));

}
