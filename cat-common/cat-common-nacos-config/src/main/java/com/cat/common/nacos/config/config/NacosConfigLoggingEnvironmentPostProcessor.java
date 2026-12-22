package com.cat.common.nacos.config.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

/**
 * Nacos 配置中心早阶段日志防劫持处理器。
 * <p>
 * 必须在 {@link ConfigDataEnvironmentPostProcessor} 之前执行：当应用通过 {@code spring.config.import}
 * 拉取 Nacos 远端配置时，{@code NacosConfigDataLoader} 会在配置数据加载阶段提前触发 {@code NacosLogging} 初始化。
 * 若未在此之前写入 {@code nacos.logging.default.config.enabled=false}，Nacos Client 将加载内置的
 * {@code nacos-log4j2.xml}（含已废弃的 {@code packages} 属性且无 Root Logger），并启动周期性重载线程持续干扰全仓 Log4j2。
 * </p>
 * <p>
 * 若调用方已通过 JVM 参数（{@code -Dnacos.logging.default.config.enabled=...}）、环境变量或命令行参数显式指定该属性，
 * 本处理器保持静默不覆盖。
 * </p>
 */
public class NacosConfigLoggingEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String PROPERTY_SOURCE_NAME = "catNacosConfigLoggingDefaults";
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
