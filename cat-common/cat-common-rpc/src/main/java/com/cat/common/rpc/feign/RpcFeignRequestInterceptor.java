package com.cat.common.rpc.feign;

import com.cat.common.rpc.support.RpcHeaderPropagator;
import feign.RequestInterceptor;
import feign.RequestTemplate;

import java.util.Collection;
import java.util.Map;

/**
 * OpenFeign 统一请求拦截器：向上游/下游服务透传 {@code X-Trace-Id} 与白名单请求头。
 */
public class RpcFeignRequestInterceptor implements RequestInterceptor {

    private final RpcHeaderPropagator headerPropagator;

    public RpcFeignRequestInterceptor(RpcHeaderPropagator headerPropagator) {
        this.headerPropagator = headerPropagator;
    }

    @Override
    public void apply(RequestTemplate template) {
        headerPropagator.propagate(
                name -> hasHeaderIgnoreCase(template.headers(), name),
                template::header
        );
    }

    private boolean hasHeaderIgnoreCase(Map<String, Collection<String>> headers, String target) {
        if (headers == null || headers.isEmpty()) {
            return false;
        }
        for (Map.Entry<String, Collection<String>> entry : headers.entrySet()) {
            if (entry.getKey() != null
                    && entry.getKey().equalsIgnoreCase(target)
                    && entry.getValue() != null
                    && !entry.getValue().isEmpty()) {
                return true;
            }
        }
        return false;
    }

}
