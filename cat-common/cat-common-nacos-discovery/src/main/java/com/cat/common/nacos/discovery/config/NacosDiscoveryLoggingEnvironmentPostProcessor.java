package com.cat.common.nacos.discovery.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

/**
 * Nacos 服务注册与发现早阶段日志防劫持处理器。
 * <p>
 * 保证仅引入 {@code cat-common-nacos-discovery}（未引入 {@code cat-common-nacos-config}）的服务同样在
 * {@link ConfigDataEnvironmentPostProcessor} 之前默认写入 {@code nacos.logging.default.config.enabled=false}，
 * 避免 Nacos Client 加载内置 {@code nacos-log4j2.xml} 并干扰全仓 Log4j2 配置。
 * 与配置中心模块的同类处理器幂等兼容，且不覆盖外部显式配置。
 * </p>
 */
public class NacosDiscoveryLoggingEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String PROPERTY_SOURCE_NAME = "catNacosDiscoveryLoggingDefaults";
    static final String PROP_NACOS_DEFAULT_LOGGING = "nacos.logging.default.config.enabled";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!environment.containsProperty(PROP_NACOS_DEFAULT_LOGGING)) {
            if (System.getProperty(PROP_NACOS_DEFAULT_LOGGING) == null) {
                System.setProperty(PROP_NACOS_DEFAULT_LOGGING, "false");
            }
            environment.getPropertySources().addLast(
                    new MapPropertySource(PROPERTY_SOURCE_NAME, Map.of(PROP_NACOS_DEFAULT_LOGGING, "false")));
        }
    }

    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER - 1;
    }

}
