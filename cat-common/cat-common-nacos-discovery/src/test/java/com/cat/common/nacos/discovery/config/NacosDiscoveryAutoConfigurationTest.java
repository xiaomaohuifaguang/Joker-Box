package com.cat.common.nacos.discovery.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("cat-common-nacos-discovery 自动配置单元测试")
class NacosDiscoveryAutoConfigurationTest {

    private ApplicationContextRunner newRunner(com.alibaba.cloud.nacos.NacosDiscoveryProperties stubProps) {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(NacosDiscoveryAutoConfiguration.class))
                .withInitializer(ctx -> ctx.getBeanFactory().registerSingleton("nacosDiscoveryProperties", stubProps));
    }

    private com.alibaba.cloud.nacos.NacosDiscoveryProperties stubProperties() {
        com.alibaba.cloud.nacos.NacosDiscoveryProperties props = new com.alibaba.cloud.nacos.NacosDiscoveryProperties();
        Map<String, String> existing = new LinkedHashMap<>();
        existing.put("existing-key", "origin");
        props.setMetadata(existing);
        return props;
    }

    @Test
    @DisplayName("早阶段日志防劫持处理器应先于 ConfigDataEnvironmentPostProcessor 执行并默认关闭 Nacos 内置日志")
    void loggingPostProcessorRunsBeforeConfigDataAndDisablesNacosDefaultLogging() {
        String key = NacosDiscoveryLoggingEnvironmentPostProcessor.PROP_NACOS_DEFAULT_LOGGING;
        String previous = System.getProperty(key);
        System.clearProperty(key);
        try {
            NacosDiscoveryLoggingEnvironmentPostProcessor processor = new NacosDiscoveryLoggingEnvironmentPostProcessor();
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
        String key = NacosDiscoveryLoggingEnvironmentPostProcessor.PROP_NACOS_DEFAULT_LOGGING;
        String previous = System.getProperty(key);
        System.clearProperty(key);
        try {
            StandardEnvironment env = new StandardEnvironment();
            env.getPropertySources().addFirst(new MapPropertySource("explicit", Map.of(key, "true")));

            new NacosDiscoveryLoggingEnvironmentPostProcessor().postProcessEnvironment(env, new SpringApplication());

            assertEquals("true", env.getProperty(key));
            assertNull(System.getProperty(key));
        } finally {
            restoreSystemProperty(key, previous);
        }
    }

    @Test
    @DisplayName("默认开启时应注入 startup-time、app-version 及自定义 metadata，且不覆盖已有同名 Key")
    void injectsMetadataWithoutOverwritingExistingKeys() {
        com.alibaba.cloud.nacos.NacosDiscoveryProperties stub = stubProperties();
        newRunner(stub)
                .withPropertyValues(
                        "cat.nacos.discovery.version=1.2.0",
                        "cat.nacos.discovery.metadata.zone=hz-a",
                        "cat.nacos.discovery.metadata.existing-key=override-attempt"
                )
                .run(context -> {
                    assertTrue(context.containsBean("catNacosDiscoveryMetadataInitializer"));
                    Map<String, String> metadata = stub.getMetadata();
                    assertNotNull(metadata.get(NacosDiscoveryAutoConfiguration.METADATA_STARTUP_TIME));
                    assertEquals("1.2.0", metadata.get(NacosDiscoveryAutoConfiguration.METADATA_APP_VERSION));
                    assertEquals("hz-a", metadata.get("zone"));
                    assertEquals("origin", metadata.get("existing-key"));
                });
    }

    @Test
    @DisplayName("spring.cloud.nacos.discovery.enabled=false 时应整体关闭自动配置")
    void backsOffWhenNacosDiscoveryDisabled() {
        com.alibaba.cloud.nacos.NacosDiscoveryProperties stub = stubProperties();
        newRunner(stub)
                .withPropertyValues("spring.cloud.nacos.discovery.enabled=false")
                .run(context -> {
                    assertFalse(context.containsBean("catNacosDiscoveryMetadataInitializer"));
                    assertNull(stub.getMetadata().get(NacosDiscoveryAutoConfiguration.METADATA_STARTUP_TIME));
                });
    }

    @Test
    @DisplayName("cat.nacos.discovery.inject-metadata=false 时应跳过元数据注入")
    void skipsMetadataInjectionWhenFlagDisabled() {
        com.alibaba.cloud.nacos.NacosDiscoveryProperties stub = stubProperties();
        newRunner(stub)
                .withPropertyValues("cat.nacos.discovery.inject-metadata=false")
                .run(context -> {
                    assertFalse(context.containsBean("catNacosDiscoveryMetadataInitializer"));
                    assertNull(stub.getMetadata().get(NacosDiscoveryAutoConfiguration.METADATA_STARTUP_TIME));
                });
    }

    private static void restoreSystemProperty(String key, String previous) {
        if (previous == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, previous);
        }
    }

}
