package com.cat.common.rpc.config;

import com.cat.common.rpc.feign.RpcFeignErrorDecoder;
import com.cat.common.rpc.feign.RpcFeignRequestInterceptor;
import com.cat.common.rpc.rest.LoadBalancedRestClientFactory;
import com.cat.common.rpc.rest.RpcRestClientInterceptor;
import com.cat.common.rpc.support.RpcHeaderPropagator;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.Logger;
import feign.RequestInterceptor;
import feign.codec.ErrorDecoder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * 服务间 RPC/HTTP 调用自动配置：
 * <ul>
 *   <li>统一装配 {@link RpcHeaderPropagator}，负责 {@code X-Trace-Id} 与白名单请求头透传；</li>
 *   <li>当 OpenFeign 存在时，自动装配请求拦截器、全局日志级别与 {@code HttpResult} 业务异常解码器；</li>
 *   <li>当 {@link RestClient} 存在时，自动装配透传拦截器与 {@link LoadBalancedRestClientFactory}（不影响默认直连外部的 {@code RestClient.Builder}）。</li>
 * </ul>
 */
@AutoConfiguration
@EnableConfigurationProperties(RpcProperties.class)
@ConditionalOnProperty(prefix = "cat.rpc", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RpcAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public RpcHeaderPropagator rpcHeaderPropagator(RpcProperties properties) {
        return new RpcHeaderPropagator(properties);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(RequestInterceptor.class)
    static class OpenFeignRpcConfiguration {

        @Bean
        @ConditionalOnMissingBean(RpcFeignRequestInterceptor.class)
        public RpcFeignRequestInterceptor rpcFeignRequestInterceptor(RpcHeaderPropagator headerPropagator) {
            return new RpcFeignRequestInterceptor(headerPropagator);
        }

        @Bean
        @ConditionalOnMissingBean(Logger.Level.class)
        public Logger.Level rpcFeignLoggerLevel(RpcProperties properties) {
            Logger.Level level = properties.getFeign() != null ? properties.getFeign().getLogLevel() : null;
            return level != null ? level : Logger.Level.BASIC;
        }

        @Bean
        @ConditionalOnMissingBean(ErrorDecoder.class)
        @ConditionalOnProperty(prefix = "cat.rpc.feign", name = "decode-http-result-error", havingValue = "true", matchIfMissing = true)
        public ErrorDecoder rpcFeignErrorDecoder(ObjectProvider<ObjectMapper> objectMapperProvider) {
            ObjectMapper mapper = objectMapperProvider.getIfAvailable(ObjectMapper::new);
            return new RpcFeignErrorDecoder(mapper);
        }

    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(RestClient.class)
    static class RestClientRpcConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public RpcRestClientInterceptor rpcRestClientInterceptor(RpcHeaderPropagator headerPropagator) {
            return new RpcRestClientInterceptor(headerPropagator);
        }

        @Bean
        @ConditionalOnMissingBean
        public LoadBalancedRestClientFactory loadBalancedRestClientFactory(
                ObjectProvider<RestClient.Builder> baseBuilderProvider,
                ObjectProvider<LoadBalancerInterceptor> loadBalancerInterceptorProvider,
                RpcRestClientInterceptor rpcRestClientInterceptor) {
            return new LoadBalancedRestClientFactory(
                    baseBuilderProvider, loadBalancerInterceptorProvider, rpcRestClientInterceptor);
        }

    }

}
