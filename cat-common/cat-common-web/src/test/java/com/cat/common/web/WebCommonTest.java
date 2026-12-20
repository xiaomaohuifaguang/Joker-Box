package com.cat.common.web;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.exception.RateLimitException;
import com.cat.common.model.response.HttpResult;
import com.cat.common.web.advice.GlobalExceptionHandler;
import com.cat.common.web.config.WebAutoConfiguration;
import com.cat.common.web.config.WebMvcConfig;
import com.cat.common.web.filter.TraceIdFilter;
import com.cat.common.web.util.ServletUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * cat-common-web TraceIdFilter / ServletUtils / GlobalExceptionHandler / Jackson 定制器 L1 单元测试
 */
@DisplayName("cat-common-web 单元测试")
class WebCommonTest {

    @AfterEach
    void cleanup() {
        RequestContextHolder.resetRequestAttributes();
        MDC.clear();
    }

    @Test
    @DisplayName("TraceIdFilter 应透传合法 X-Trace-Id、拒绝非法注入字符并在请求结束后清理 MDC")
    void traceIdFilterShouldPropagateSafeIdRejectInjectionAndCleanMdc() throws Exception {
        TraceIdFilter filter = new TraceIdFilter();
        AtomicReference<String> observedMdc = new AtomicReference<>();
        FilterChain chain = (req, res) -> observedMdc.set(MDC.get(TraceIdFilter.MDC_KEY));

        // 1. 合法透传
        MockHttpServletRequest validReq = new MockHttpServletRequest();
        validReq.addHeader(TraceIdFilter.HEADER_NAME, "  req_abc-123  ");
        MockHttpServletResponse validRes = new MockHttpServletResponse();
        filter.doFilter(validReq, validRes, chain);
        assertThat(observedMdc.get()).isEqualTo("req_abc-123");
        assertThat(validRes.getHeader(TraceIdFilter.HEADER_NAME)).isEqualTo("req_abc-123");
        assertThat(MDC.get(TraceIdFilter.MDC_KEY)).isNull();

        // 2. 非法注入（含换行符/空格）应重新生成 UUID
        MockHttpServletRequest badReq = new MockHttpServletRequest();
        badReq.addHeader(TraceIdFilter.HEADER_NAME, "evil\r\nFAKE LOG");
        MockHttpServletResponse badRes = new MockHttpServletResponse();
        filter.doFilter(badReq, badRes, chain);
        assertThat(observedMdc.get()).matches("^[0-9a-f]{32}$");
        assertThat(badRes.getHeader(TraceIdFilter.HEADER_NAME)).isEqualTo(observedMdc.get());
        assertThat(MDC.get(TraceIdFilter.MDC_KEY)).isNull();
    }

    @Test
    @DisplayName("ServletUtils 应按 X-Forwarded-For -> X-Real-IP -> remoteAddr 顺序解析真实 IP 并正确输出 JSON")
    void servletUtilsShouldResolveClientIpAndWriteJson() throws Exception {
        assertThat(ServletUtils.getRequest()).isNull();
        assertThat(ServletUtils.getResponse()).isNull();
        assertThat(ServletUtils.getClientIp(null)).isEmpty();

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse res = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req, res));

        assertThat(ServletUtils.getRequest()).isSameAs(req);
        assertThat(ServletUtils.getResponse()).isSameAs(res);
        assertThat(ServletUtils.getClientIp()).isEqualTo("10.0.0.1");

        req.addHeader("X-Real-IP", "10.0.0.2");
        assertThat(ServletUtils.getClientIp(req)).isEqualTo("10.0.0.2");

        req.addHeader("X-Forwarded-For", "unknown");
        assertThat(ServletUtils.getClientIp(req)).isEqualTo("10.0.0.2");

        MockHttpServletRequest forwarded = new MockHttpServletRequest();
        forwarded.addHeader("X-Forwarded-For", "203.0.113.10, 10.0.0.1");
        assertThat(ServletUtils.getClientIp(forwarded)).isEqualTo("203.0.113.10");

        ServletUtils.writeJson(res, HttpResult.back("ok"), new ObjectMapper());
        assertThat(res.getContentType()).startsWith("application/json");
        assertThat(res.getContentAsString()).contains("\"data\":\"ok\"");
    }

    @Test
    @DisplayName("GlobalExceptionHandler 应将各类异常转为规范 HttpResult，且 500 兜底不泄露内部消息")
    void globalExceptionHandlerShouldMapAllExceptionsSafely() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/demo/test");

        HttpResult<?> biz = handler.handleBusiness(new BaseBusinessException(400L, "业务拒绝"), req);
        assertThat(biz.getCode()).isEqualTo(400L);
        assertThat(biz.getMsg()).isEqualTo("业务拒绝");

        MockHttpServletResponse res = new MockHttpServletResponse();
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "dto");
        binding.addError(new FieldError("dto", "name", "名称不能为空"));
        binding.addError(new FieldError("dto", "age", null));
        HttpResult<?> bindRes = handler.handleBind(new BindException(binding), req, res);
        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(bindRes.getCode()).isEqualTo(400L);
        assertThat(bindRes.getMsg()).isEqualTo("名称不能为空；age 不合法");

        ConstraintViolation<?> violation = mock(ConstraintViolation.class);
        when(violation.getMessage()).thenReturn("ID 不能为空");
        HttpResult<?> cvRes = handler.handleConstraintViolation(
                new ConstraintViolationException(Set.of(violation)), req, new MockHttpServletResponse());
        assertThat(cvRes.getCode()).isEqualTo(400L);
        assertThat(cvRes.getMsg()).isEqualTo("ID 不能为空");

        HttpResult<?> missRes = handler.handleMissingParam(
                new MissingServletRequestParameterException("id", "String"), req, new MockHttpServletResponse());
        assertThat(missRes.getMsg()).contains("id");

        HttpResult<?> mismatchRes = handler.handleTypeMismatch(
                new MethodArgumentTypeMismatchException("abc", Integer.class, "page", null, new NumberFormatException()),
                req, new MockHttpServletResponse());
        assertThat(mismatchRes.getMsg()).contains("page");

        HttpResult<?> unreadableRes = handler.handleNotReadable(
                new HttpMessageNotReadableException("bad json", new MockHttpInputMessage(new byte[0])),
                req, new MockHttpServletResponse());
        assertThat(unreadableRes.getCode()).isEqualTo(400L);

        MockHttpServletResponse res404 = new MockHttpServletResponse();
        HttpResult<?> notFoundRes = handler.handleNotFound(
                new NoResourceFoundException(HttpMethod.GET, "/missing"), req, res404);
        assertThat(res404.getStatus()).isEqualTo(404);
        assertThat(notFoundRes.getCode()).isEqualTo(404L);

        MockHttpServletResponse res405 = new MockHttpServletResponse();
        HttpResult<?> methodRes = handler.handleMethodNotSupported(
                new HttpRequestMethodNotSupportedException("DELETE"), req, res405);
        assertThat(res405.getStatus()).isEqualTo(405);
        assertThat(methodRes.getCode()).isEqualTo(405L);
        assertThat(methodRes.getMsg()).contains("DELETE");

        MockHttpServletResponse res429 = new MockHttpServletResponse();
        HttpResult<?> rateLimitRes = handler.handleRateLimit(
                new RateLimitException("操作太快啦", 10L, 0L, 12L, 1800000012L), req, res429);
        assertThat(res429.getStatus()).isEqualTo(429);
        assertThat(res429.getHeader(RateLimitException.HEADER_LIMIT)).isEqualTo("10");
        assertThat(res429.getHeader(RateLimitException.HEADER_REMAINING)).isEqualTo("0");
        assertThat(res429.getHeader(RateLimitException.HEADER_RESET)).isEqualTo("1800000012");
        assertThat(res429.getHeader(RateLimitException.HEADER_RETRY_AFTER)).isEqualTo("12");
        assertThat(rateLimitRes.getCode()).isEqualTo(429L);
        assertThat(rateLimitRes.getMsg()).isEqualTo("操作太快啦");

        MockHttpServletResponse res500 = new MockHttpServletResponse();
        HttpResult<?> sysRes = handler.handleException(
                new RuntimeException("SELECT * FROM secret_table failed"), req, res500);
        assertThat(res500.getStatus()).isEqualTo(500);
        assertThat(sysRes.getCode()).isEqualTo(500L);
        assertThat(sysRes.getMsg()).doesNotContain("secret_table");

        // SSE / 异步异常：客户端已断或 SSE 超时应静默返回 null，普通未提交异步请求超时返回 503
        assertThat(handler.handleAsyncNotUsable(new AsyncRequestNotUsableException("broken pipe"), req)).isNull();

        MockHttpServletResponse sseTimeoutRes = new MockHttpServletResponse();
        sseTimeoutRes.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
        assertThat(handler.handleAsyncTimeout(new AsyncRequestTimeoutException(), req, sseTimeoutRes)).isNull();

        MockHttpServletResponse committedTimeoutRes = new MockHttpServletResponse();
        committedTimeoutRes.setCommitted(true);
        assertThat(handler.handleAsyncTimeout(new AsyncRequestTimeoutException(), req, committedTimeoutRes)).isNull();

        MockHttpServletResponse plainTimeoutRes = new MockHttpServletResponse();
        HttpResult<?> timeoutResult = handler.handleAsyncTimeout(new AsyncRequestTimeoutException(), req, plainTimeoutRes);
        assertThat(plainTimeoutRes.getStatus()).isEqualTo(503);
        assertThat(timeoutResult).isNotNull();
        assertThat(timeoutResult.getCode()).isEqualTo(500L);
    }

    @Test
    @DisplayName("WebAutoConfiguration Jackson 定制器应将时间格式化为标准串、Long 转字符串并保持 primitive long 为数字")
    void jacksonCustomizerShouldFormatDateTimeAndDistinguishLongTypes() throws Exception {
        WebAutoConfiguration config = new WebAutoConfiguration();
        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        config.catJacksonCustomizer().customize(builder);
        ObjectMapper om = builder.build();

        SamplePayload payload = new SamplePayload(
                LocalDateTime.of(2026, 5, 24, 9, 8, 7),
                LocalDate.of(2026, 5, 24),
                LocalTime.of(9, 8, 7),
                9007199254740993L,
                200L
        );

        String json = om.writeValueAsString(payload);
        assertThat(json)
                .contains("\"dateTime\":\"2026-05-24 09:08:07\"")
                .contains("\"date\":\"2026-05-24\"")
                .contains("\"time\":\"09:08:07\"")
                .contains("\"snowflakeId\":\"9007199254740993\"")
                .contains("\"total\":200");

        SamplePayload restored = om.readValue(json.getBytes(StandardCharsets.UTF_8), SamplePayload.class);
        assertThat(restored).isEqualTo(payload);

        // 验证 TraceIdFilter 以最高优先级注册且 CORS 暴露 X-Trace-Id 与 Content-Disposition
        var registration = config.catTraceIdFilterRegistration();
        assertThat(registration.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE);
        assertThat(registration.getUrlPatterns()).contains("/*");

        TestableCorsRegistry corsRegistry = new TestableCorsRegistry();
        new WebMvcConfig().addCorsMappings(corsRegistry);
        CorsConfiguration cors = corsRegistry.configs().get("/**");
        assertThat(cors).isNotNull();
        assertThat(cors.getExposedHeaders()).contains(
                TraceIdFilter.HEADER_NAME,
                HttpHeaders.CONTENT_DISPOSITION,
                RateLimitException.HEADER_LIMIT,
                RateLimitException.HEADER_REMAINING,
                RateLimitException.HEADER_RESET,
                RateLimitException.HEADER_RETRY_AFTER
        );
    }

    static class TestableCorsRegistry extends CorsRegistry {
        java.util.Map<String, CorsConfiguration> configs() {
            return getCorsConfigurations();
        }
    }

    record SamplePayload(LocalDateTime dateTime, LocalDate date, LocalTime time, Long snowflakeId, long total) {
    }

}
