package com.cat.common.rpc.support;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.rpc.config.RpcProperties;
import com.cat.common.rpc.feign.RpcFeignErrorDecoder;
import com.cat.common.rpc.feign.RpcFeignRequestInterceptor;
import com.cat.common.rpc.rest.LoadBalancedRestClientFactory;
import com.cat.common.rpc.rest.RpcRestClientInterceptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import feign.Response;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.service.annotation.GetExchange;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("cat-common-rpc 请求头透传、Feign 异常解码与 RestClient 工厂测试")
class RpcHeaderAndClientsTest {

    @AfterEach
    void tearDown() {
        MDC.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("Feign 拦截器应透传 MDC traceId 与白名单请求头，拦截 Host 等危险头且不覆盖调用方显式头")
    void feignInterceptorPropagatesTraceAndWhitelistedHeaders() {
        MDC.put("traceId", "trace-xyz-001");
        MockHttpServletRequest servletRequest = new MockHttpServletRequest();
        servletRequest.addHeader("Authorization", "Bearer jwt-token-123");
        servletRequest.addHeader("X-API-Key", "ak-secret");
        servletRequest.addHeader("Host", "evil-host.local");
        servletRequest.addHeader("Cookie", "sid=should-not-forward");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(servletRequest));

        RpcProperties props = new RpcProperties();
        props.setPropagateHeaders(List.of("Authorization", "X-API-Key", "Host"));
        RpcFeignRequestInterceptor interceptor = new RpcFeignRequestInterceptor(new RpcHeaderPropagator(props));

        RequestTemplate template = new RequestTemplate();
        template.header("X-API-Key", "explicit-override");
        interceptor.apply(template);

        Map<String, Collection<String>> headers = template.headers();
        assertEquals(List.of("trace-xyz-001"), List.copyOf(headers.get("X-Trace-Id")));
        assertEquals(List.of("Bearer jwt-token-123"), List.copyOf(headers.get("Authorization")));
        assertEquals(List.of("explicit-override"), List.copyOf(headers.get("X-API-Key")));
        assertFalse(headers.containsKey("Host"));
        assertFalse(headers.containsKey("Cookie"));
    }

    @Test
    @DisplayName("无 Servlet 请求上下文（MQ/定时任务线程）仍能透传或自动生成 X-Trace-Id")
    void worksWithoutServletRequestContext() {
        RpcHeaderPropagator propagator = new RpcHeaderPropagator(new RpcProperties());
        Map<String, String> resolved = propagator.resolveHeaders();
        assertTrue(resolved.containsKey("X-Trace-Id"));
        assertEquals(32, resolved.get("X-Trace-Id").length());
    }

    @Test
    @DisplayName("RestClient 拦截器应注入 X-Trace-Id 与白名单鉴权头")
    void restClientInterceptorInjectsHeaders() throws Exception {
        MDC.put("traceId", "rest-trace-888");
        MockHttpServletRequest servletRequest = new MockHttpServletRequest();
        servletRequest.addHeader("Authorization", "Bearer rest-token");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(servletRequest));

        RpcRestClientInterceptor interceptor = new RpcRestClientInterceptor(new RpcHeaderPropagator(new RpcProperties()));
        MockClientHttpRequest outbound = new MockClientHttpRequest(HttpMethod.GET, URI.create("http://cat-service-ai/ping"));

        interceptor.intercept(outbound, new byte[0], (req, body) ->
                new MockClientHttpResponse("ok".getBytes(StandardCharsets.UTF_8), HttpStatus.OK));

        HttpHeaders headers = outbound.getHeaders();
        assertEquals("rest-trace-888", headers.getFirst("X-Trace-Id"));
        assertEquals("Bearer rest-token", headers.getFirst("Authorization"));
    }

    @Test
    @DisplayName("Feign ErrorDecoder 应将下游标准 HttpResult JSON 还原为 BaseBusinessException，非 JSON 降级为 FeignException")
    void feignErrorDecoderHandlesHttpResultAndFallback() {
        RpcFeignErrorDecoder decoder = new RpcFeignErrorDecoder(new ObjectMapper());
        Request dummyReq = Request.create(Request.HttpMethod.GET, "http://cat-service-simple/api",
                Map.of(), null, StandardCharsets.UTF_8, null);

        Response jsonResp = Response.builder()
                .status(400)
                .reason("Bad Request")
                .request(dummyReq)
                .headers(Map.of(HttpHeaders.CONTENT_TYPE, List.of(MediaType.APPLICATION_JSON_VALUE)))
                .body("{\"code\":403,\"msg\":\"无权访问该资源\"}", StandardCharsets.UTF_8)
                .build();
        Exception decoded = decoder.decode("DemoClient#get()", jsonResp);
        assertInstanceOf(BaseBusinessException.class, decoded);
        BaseBusinessException biz = (BaseBusinessException) decoded;
        assertEquals(403L, biz.getCode());
        assertEquals("无权访问该资源", biz.getMessage());

        Response htmlResp = Response.builder()
                .status(502)
                .reason("Bad Gateway")
                .request(dummyReq)
                .headers(Map.of())
                .body("<html>502 Bad Gateway</html>", StandardCharsets.UTF_8)
                .build();
        Exception fallback = decoder.decode("DemoClient#get()", htmlResp);
        assertInstanceOf(FeignException.class, fallback);
    }

    interface SampleHttpExchangeClient {
        @GetExchange("/ping")
        String ping();
    }

    @Test
    @DisplayName("LoadBalancedRestClientFactory 可创建服务专属 RestClient 与 @HttpExchange 代理且不冲突默认 Builder")
    void loadBalancedRestClientFactoryCreatesServiceClientAndProxy() {
        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory();
        LoadBalancedRestClientFactory factory = new LoadBalancedRestClientFactory(
                beanFactory.getBeanProvider(RestClient.Builder.class),
                beanFactory.getBeanProvider(LoadBalancerInterceptor.class),
                new RpcRestClientInterceptor(new RpcHeaderPropagator(new RpcProperties()))
        );

        assertNotNull(factory.forService("cat-service-ai"));
        assertNotNull(factory.createHttpClient("cat-service-ai", SampleHttpExchangeClient.class));
    }

}
