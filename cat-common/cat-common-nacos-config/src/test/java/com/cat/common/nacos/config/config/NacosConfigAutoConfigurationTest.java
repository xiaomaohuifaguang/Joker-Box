package com.cat.common.nacos.config.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.context.environment.EnvironmentChangeEvent;
import org.springframework.core.Ordered;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("cat-common-nacos-config 自动配置与环境兜底单元测试")
class NacosConfigAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(NacosConfigAutoConfiguration.class));

    @Test
    @DisplayName("早阶段日志防劫持处理器应先于 ConfigDataEnvironmentPostProcessor 执行并默认关闭 Nacos 内置日志")
    void loggingPostProcessorRunsBeforeConfigDataAndDisablesNacosDefaultLogging() {
        String key = NacosConfigLoggingEnvironmentPostProcessor.PROP_NACOS_DEFAULT_LOGGING;
        String previous = System.getProperty(key);
        System.clearProperty(key);
        try {
            NacosConfigLoggingEnvironmentPostProcessor processor = new NacosConfigLoggingEnvironmentPostProcessor();
            assertTrue(processor.getOrder() < ConfigDataEnvironmentPostProcessor.ORDER);

            StandardEnvironment env = new StandardEnvironment();
            processor.postProcessEnvironment(env, new SpringApplication());

            assertEquals("false", env.getProperty(key));
            assertEquals("false", System.getProperty(key));
        } finally {
            restoreSystemProperty(key, previous);
        }
    }

    @Test
    @DisplayName("外部已显式指定 nacos.logging.default.config.enabled 时，早阶段处理器不得覆盖")
    void loggingPostProcessorRespectsExplicitOverride() {
        String key = NacosConfigLoggingEnvironmentPostProcessor.PROP_NACOS_DEFAULT_LOGGING;
        String previous = System.getProperty(key);
        System.clearProperty(key);
        try {
            StandardEnvironment env = new StandardEnvironment();
            env.getPropertySources().addFirst(new MapPropertySource("explicit", Map.of(key, "true")));

            new NacosConfigLoggingEnvironmentPostProcessor().postProcessEnvironment(env, new SpringApplication());

            assertEquals("true", env.getProperty(key));
            assertNull(System.getProperty(key));
        } finally {
            restoreSystemProperty(key, previous);
        }
    }

    @Test
    @DisplayName("关闭 Nacos Config 且未显式配置 import-check 时，EnvironmentPostProcessor 应晚于 ConfigData 执行并关闭 import-check")
    void postProcessorDisablesImportCheckWhenConfigDisabled() {
        NacosConfigDefaultsEnvironmentPostProcessor processor = new NacosConfigDefaultsEnvironmentPostProcessor();
        assertTrue(processor.getOrder() > ConfigDataEnvironmentPostProcessor.ORDER);
        assertTrue(processor.getOrder() < Ordered.LOWEST_PRECEDENCE);

        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                NacosConfigDefaultsEnvironmentPostProcessor.PROP_CONFIG_ENABLED, "false"
        )));

        processor.postProcessEnvironment(env, new SpringApplication());

        assertEquals("false", env.getProperty(NacosConfigDefaultsEnvironmentPostProcessor.PROP_IMPORT_CHECK_ENABLED));
    }

    @Test
    @DisplayName("用户显式配置 import-check.enabled=true 时，EnvironmentPostProcessor 不得覆盖用户配置")
    void postProcessorRespectsExplicitImportCheckOverride() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                NacosConfigDefaultsEnvironmentPostProcessor.PROP_CONFIG_ENABLED, "false",
                NacosConfigDefaultsEnvironmentPostProcessor.PROP_IMPORT_CHECK_ENABLED, "true"
        )));

        new NacosConfigDefaultsEnvironmentPostProcessor().postProcessEnvironment(env, new SpringApplication());

        assertEquals("true", env.getProperty(NacosConfigDefaultsEnvironmentPostProcessor.PROP_IMPORT_CHECK_ENABLED));
    }

    @Test
    @DisplayName("默认开启时应注册刷新审计监听器，关闭开关时应退避")
    void autoConfigurationRegistersAndBacksOffRefreshLogger() {
        contextRunner.run(context -> {
            assertTrue(context.containsBean("catNacosConfigRefreshLogger"));
            assertDoesNotThrow(() -> context.publishEvent(new EnvironmentChangeEvent(Set.of("cat.demo.timeout"))));
        });

        contextRunner
                .withPropertyValues("spring.cloud.nacos.config.enabled=false")
                .run(context -> assertFalse(context.containsBean("catNacosConfigRefreshLogger")));

        contextRunner
                .withPropertyValues("cat.nacos.config.log-refresh-events=false")
                .run(context -> assertFalse(context.containsBean("catNacosConfigRefreshLogger")));
    }

    private static void restoreSystemProperty(String key, String previous) {
        if (previous == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, previous);
        }
    }

}
