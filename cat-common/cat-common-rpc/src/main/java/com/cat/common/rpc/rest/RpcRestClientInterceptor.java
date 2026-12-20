package com.cat.common.rpc.rest;

import com.cat.common.rpc.support.RpcHeaderPropagator;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.lang.NonNull;

import java.io.IOException;

/**
 * Spring {@code RestClient} 统一请求拦截器：与 OpenFeign 共享同一套 {@code X-Trace-Id} 及白名单请求头透传规则。
 */
public class RpcRestClientInterceptor implements ClientHttpRequestInterceptor {

    private final RpcHeaderPropagator headerPropagator;

    public RpcRestClientInterceptor(RpcHeaderPropagator headerPropagator) {
        this.headerPropagator = headerPropagator;
    }

    @Override
    @NonNull
    public ClientHttpResponse intercept(@NonNull HttpRequest request,
                                        @NonNull byte[] body,
                                        @NonNull ClientHttpRequestExecution execution) throws IOException {
        headerPropagator.propagate(
                name -> request.getHeaders().containsKey(name),
                (name, value) -> request.getHeaders().add(name, value)
        );
        return execution.execute(request, body);
    }

}
