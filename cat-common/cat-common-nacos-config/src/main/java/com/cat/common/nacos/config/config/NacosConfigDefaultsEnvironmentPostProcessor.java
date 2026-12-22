package com.cat.common.nacos.config.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

/**
 * Nacos 配置中心启动默认兜底处理器：
 * 当业务或测试显式设置 {@code spring.cloud.nacos.config.enabled=false} 且未单独指定
 * {@code spring.cloud.nacos.config.import-check.enabled} 时，自动将 import-check 默认置为 {@code false}，
 * 避免关闭 Nacos 配置中心后仍触发 {@code No spring.config.import property has been defined} 启动报错。
 * <p>
 * 注：Nacos Client 日志防劫持（{@code nacos.logging.default.config.enabled=false}）需早于
 * {@code ConfigDataEnvironmentPostProcessor} 生效，已由 {@link NacosConfigLoggingEnvironmentPostProcessor} 承担。
 * </p>
 */
public class NacosConfigDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String PROPERTY_SOURCE_NAME = "catNacosConfigDefaults";
    static final String PROP_CONFIG_ENABLED = "spring.cloud.nacos.config.enabled";
    static final String PROP_IMPORT_CHECK_ENABLED = "spring.cloud.nacos.config.import-check.enabled";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String configEnabled = environment.getProperty(PROP_CONFIG_ENABLED);
        if ("false".equalsIgnoreCase(configEnabled) && !environment.containsProperty(PROP_IMPORT_CHECK_ENABLED)) {
            environment.getPropertySources().addLast(
                    new MapPropertySource(PROPERTY_SOURCE_NAME, Map.of(PROP_IMPORT_CHECK_ENABLED, "false")));
        }
    }

    @Override
    public int getOrder() {
        // 晚于 ConfigDataEnvironmentPostProcessor（已加载 application*.yaml）且早于 NacosConfigDataMissingEnvironmentPostProcessor（LOWEST_PRECEDENCE）
        return Ordered.LOWEST_PRECEDENCE - 10;
    }

}
