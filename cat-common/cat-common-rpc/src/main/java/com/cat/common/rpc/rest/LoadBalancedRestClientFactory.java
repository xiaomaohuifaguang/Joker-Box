package com.cat.common.rpc.rest;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.util.Assert;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * 负载均衡 {@link RestClient} 工厂（支持原生 {@code RestClient} 与 Spring 6 {@code @HttpExchange} 声明式代理）。
 * <p>
 * 采用独立工厂 Bean 而非覆盖 Spring Boot 默认 {@link RestClient.Builder}，
 * 避免与直连外部 HTTP 地址（如 MinerU、第三方 API）的默认 {@code RestClient.Builder} 产生 Bean 冲突或误触发服务发现拦截。
 * </p>
 */
public class LoadBalancedRestClientFactory {

    private final ObjectProvider<RestClient.Builder> baseBuilderProvider;
    private final ObjectProvider<LoadBalancerInterceptor> loadBalancerInterceptorProvider;
    private final RpcRestClientInterceptor rpcRestClientInterceptor;

    public LoadBalancedRestClientFactory(ObjectProvider<RestClient.Builder> baseBuilderProvider,
                                         ObjectProvider<LoadBalancerInterceptor> loadBalancerInterceptorProvider,
                                         RpcRestClientInterceptor rpcRestClientInterceptor) {
        this.baseBuilderProvider = baseBuilderProvider;
        this.loadBalancerInterceptorProvider = loadBalancerInterceptorProvider;
        this.rpcRestClientInterceptor = rpcRestClientInterceptor;
    }

    /**
     * 创建一个全新的、已挂载服务发现负载均衡与平台透传拦截器的 {@link RestClient.Builder}
     */
    public RestClient.Builder builder() {
        RestClient.Builder base = baseBuilderProvider.getIfAvailable();
        RestClient.Builder builder = (base != null ? base.clone() : RestClient.builder());
        LoadBalancerInterceptor lbInterceptor = loadBalancerInterceptorProvider.getIfAvailable();
        if (lbInterceptor != null) {
            builder.requestInterceptor(lbInterceptor);
        }
        builder.requestInterceptor(rpcRestClientInterceptor);
        return builder;
    }

    /**
     * 按注册中心服务名构建负载均衡 {@link RestClient}（{@code baseUrl = http://<serviceName>}）
     */
    public RestClient forService(String serviceName) {
        Assert.hasText(serviceName, "serviceName 不能为空");
        String trimmed = serviceName.trim();
        String baseUrl = (trimmed.startsWith("http://") || trimmed.startsWith("https://"))
                ? trimmed
                : "http://" + trimmed;
        return builder().baseUrl(baseUrl).build();
    }

    /**
     * 按注册中心服务名构建 Spring 6 {@code @HttpExchange} 声明式客户端代理
     */
    public <T> T createHttpClient(String serviceName, Class<T> clientInterface) {
        Assert.notNull(clientInterface, "clientInterface 不能为空");
        RestClient restClient = forService(serviceName);
        HttpServiceProxyFactory factory = HttpServiceProxyFactory
                .builderFor(RestClientAdapter.create(restClient))
                .build();
        return factory.createClient(clientInterface);
    }

}
