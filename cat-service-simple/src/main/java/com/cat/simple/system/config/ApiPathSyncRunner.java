package com.cat.simple.system.config;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 服务启动后自动同步 API 路径的执行器（受 {@code cat.api-path-sync.enabled=true} 控制）
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "cat.api-path-sync", name = "enabled", havingValue = "true")
public class ApiPathSyncRunner implements ApplicationRunner {

    private final ApiPathScanner apiPathScanner;

    @Override
    public void run(ApplicationArguments args) {
        apiPathScanner.syncCurrentServer();
    }

}
