package com.cat.common.rpc.config;

import com.cat.common.rpc.feign.RpcFeignErrorDecoder;
import com.cat.common.rpc.feign.RpcFeignRequestInterceptor;
import com.cat.common.rpc.rest.LoadBalancedRestClientFactory;
import com.cat.common.rpc.rest.RpcRestClientInterceptor;
import com.cat.common.rpc.support.RpcHeaderPropagator;
import feign.Logger;
import feign.codec.ErrorDecoder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("cat-common-rpc 自动配置单元测试")
class RpcAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RpcAutoConfiguration.class));

    @Test
    @DisplayName("默认应装配透传器、OpenFeign 拦截器/日志级别/异常解码器及负载均衡 RestClient 工厂")
    void registersAllDefaultBeans() {
        contextRunner.run(context -> {
            assertNotNull(context.getBean(RpcHeaderPropagator.class));
            assertNotNull(context.getBean(RpcFeignRequestInterceptor.class));
            assertEquals(Logger.Level.BASIC, context.getBean(Logger.Level.class));
            assertInstanceOf(RpcFeignErrorDecoder.class, context.getBean(ErrorDecoder.class));
            assertNotNull(context.getBean(RpcRestClientInterceptor.class));
            assertNotNull(context.getBean(LoadBalancedRestClientFactory.class));
        });
    }

    @Test
    @DisplayName("cat.rpc.enabled=false 时应整体关闭自动配置")
    void backsOffWhenDisabled() {
        contextRunner
                .withPropertyValues("cat.rpc.enabled=false")
                .run(context -> {
                    assertFalse(context.containsBean("rpcHeaderPropagator"));
                    assertFalse(context.containsBean("rpcFeignRequestInterceptor"));
                    assertFalse(context.containsBean("loadBalancedRestClientFactory"));
                });
    }

    @Test
    @DisplayName("支持自定义 Feign 日志级别及关闭 HttpResult 错误解码器")
    void respectsCustomFeignProperties() {
        contextRunner
                .withPropertyValues(
                        "cat.rpc.feign.log-level=FULL",
                        "cat.rpc.feign.decode-http-result-error=false"
                )
                .run(context -> {
                    assertEquals(Logger.Level.FULL, context.getBean(Logger.Level.class));
                    assertFalse(context.containsBean("rpcFeignErrorDecoder"));
                });
    }

}
