package com.cat.common.ratelimit;

import com.cat.common.exception.RateLimitException;
import com.cat.common.ratelimit.annotation.RateLimit;
import com.cat.common.ratelimit.annotation.RateLimits;
import com.cat.common.ratelimit.aop.RateLimitAspect;
import com.cat.common.ratelimit.config.RateLimitProperties;
import com.cat.common.ratelimit.engine.LocalRateLimitEngine;
import com.cat.common.ratelimit.enums.LimitDimension;
import com.cat.common.ratelimit.enums.RateLimitAlgorithm;
import com.cat.common.ratelimit.enums.RateLimitMode;
import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.service.DefaultRateLimiterService;
import com.cat.common.ratelimit.spi.RateLimitKeyResolver;
import com.cat.common.ratelimit.spi.RateLimitSubjectProvider;
import com.cat.common.ratelimit.support.DimensionKeyResolver;
import com.cat.common.ratelimit.support.KeySanitizer;
import com.cat.common.ratelimit.support.SpelKeyEvaluator;
import com.cat.common.ratelimit.web.RateLimitHeaderWriter;
import com.cat.common.ratelimit.web.RateLimitInterceptor;
import com.cat.common.ratelimit.web.WebRateLimitSubjectProvider;
import jakarta.servlet.DispatcherType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.expression.spel.SpelEvaluationException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 限流方案 A（分层叠加 + YAML 覆写 + ignoreGlobal 豁免）及安全/工具组件全链路 L1 单元测试
 */
@DisplayName("cat-common-ratelimit 安全与方案 A 全链路测试")
class RateLimitSupportAndIntegrationTest {

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Nested
    @DisplayName("KeySanitizer / SpelKeyEvaluator / IP 防伪造 / 响应头")
    class SecurityAndUtilities {

        @Test
        @DisplayName("KeySanitizer 应保留短合法键，并对非法字符或超长输入自动哈希摘要")
        void keySanitizerShouldHashUnsafeOrOversizedSegments() {
            assertThat(KeySanitizer.sanitize("user:1001", "fallback")).isEqualTo("user:1001");
            assertThat(KeySanitizer.sanitize("   ", "fallback")).isEqualTo("fallback");

            String newlineKey = KeySanitizer.sanitize("evil\r\nkey", "fallback");
            assertThat(newlineKey).startsWith("h:").hasSize(34);

            String oversized = "a".repeat(200);
            String hashedOversized = KeySanitizer.sanitize(oversized, "fallback");
            assertThat(hashedOversized).startsWith("h:").hasSize(34);
            assertThat(KeySanitizer.sanitize(oversized, "fallback")).isEqualTo(hashedOversized);
        }

        @Test
        @DisplayName("SpelKeyEvaluator 应支持嵌套只读属性求值，并严格阻断 T(...) 静态类注入")
        void spelEvaluatorShouldReadPropertiesAndBlockStaticTypeInjection() throws Exception {
            SpelKeyEvaluator evaluator = new SpelKeyEvaluator();
            Method method = SampleService.class.getMethod("sendMail", MailReq.class);
            Object[] args = {new MailReq("alice@example.com")};

            assertThat(evaluator.evaluate("#p0.email", method, args)).isEqualTo("alice@example.com");

            // SimpleEvaluationContext.forReadOnlyDataBinding() 禁止引用静态类与执行任意方法
            assertThatThrownBy(() -> evaluator.evaluate("T(java.lang.Runtime).getRuntime()", method, args))
                    .isInstanceOf(SpelEvaluationException.class);
        }

        @Test
        @DisplayName("WebRateLimitSubjectProvider 默认不信任 X-Forwarded-For，仅在 trustProxyHeaders=true 时解析代理头")
        void webSubjectProviderShouldRespectTrustProxyHeaders() {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.setRemoteAddr("198.51.100.7");
            req.addHeader("X-Forwarded-For", "1.1.1.1, 2.2.2.2");
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

            // 默认防伪造：直接取 remoteAddr
            assertThat(new WebRateLimitSubjectProvider(false).getClientIp()).isEqualTo("198.51.100.7");
            // 开启可信代理后取 X-Forwarded-For 首段
            assertThat(new WebRateLimitSubjectProvider(true).getClientIp()).isEqualTo("1.1.1.1");
        }

        @Test
        @DisplayName("RateLimitHeaderWriter 在多规则叠加时应保留 remaining 最紧张的那条配额响应头")
        void headerWriterShouldKeepTightestRemainingHeader() {
            RateLimitHeaderWriter writer = new RateLimitHeaderWriter(true);
            MockHttpServletResponse response = new MockHttpServletResponse();

            writer.write(response, RateLimitDecision.allowed(120L, 119L, 1800000060L, false));
            writer.write(response, RateLimitDecision.allowed(10L, 2L, 1800000030L, false));
            // 更宽松的规则不应覆盖掉更紧张的 remaining=2
            writer.write(response, RateLimitDecision.allowed(200L, 150L, 1800000090L, false));

            assertThat(response.getHeader(RateLimitException.HEADER_LIMIT)).isEqualTo("10");
            assertThat(response.getHeader(RateLimitException.HEADER_REMAINING)).isEqualTo("2");
            assertThat(response.getHeader(RateLimitException.HEADER_RESET)).isEqualTo("1800000030");
        }
    }

    @Nested
    @DisplayName("方案 A 全链路：全局拦截器 + AOP 切面 + ignoreGlobal + YAML overrides")
    class PlanAEndToEnd {

        @Test
        @DisplayName("全局 YAML 规则与方法 @RateLimit 默认叠加；ignoreGlobal=true 可显式豁免全局规则；多规则按细粒度优先执行")
        void shouldEnforcePlanAStackingIgnoreGlobalAndFineGrainedOrder() throws Exception {
            // given: 全局默认规则 2 次/分（IP），同时用 overrides 将注解 "demo:override" 从 1 次调大为 3 次
            AtomicLong clock = new AtomicLong(1_000_000L);
            RateLimitProperties props = new RateLimitProperties();
            props.setMode(RateLimitMode.LOCAL);

            RateLimitProperties.GlobalRule globalRule = new RateLimitProperties.GlobalRule();
            globalRule.setName("global-default");
            globalRule.setPathPatterns(List.of("/**"));
            globalRule.setDimension(LimitDimension.IP);
            globalRule.setPermits(2L);
            globalRule.setWindow(Duration.ofMinutes(1));
            globalRule.setAlgorithm(RateLimitAlgorithm.FIXED_WINDOW);
            props.setGlobalRules(List.of(globalRule));

            RateLimitProperties.RuleOverride override = new RateLimitProperties.RuleOverride();
            override.setPermits(3L);
            props.setOverrides(Map.of("demo:override", override));

            RateLimitSubjectProvider subject = new RateLimitSubjectProvider() {
                @Override
                public String getUserId() {
                    return "42";
                }

                @Override
                public boolean isAdmin() {
                    return false;
                }

                @Override
                public String getClientIp() {
                    return "10.10.0.1";
                }
            };

            RateLimitKeyResolver tenantResolver = (m, args) -> "tenant-A";
            DimensionKeyResolver dimResolver = new DimensionKeyResolver(
                    subject, new SpelKeyEvaluator(), Map.of("tenantResolver", tenantResolver));
            DefaultRateLimiterService limiterService = new DefaultRateLimiterService(
                    props, null, new LocalRateLimitEngine(1000, clock::get), subject, null, clock::get);
            RateLimitHeaderWriter headerWriter = new RateLimitHeaderWriter(true);

            RateLimitInterceptor interceptor = new RateLimitInterceptor(
                    props, props::getGlobalRules, limiterService, dimResolver, headerWriter);
            RateLimitAspect aspect = new RateLimitAspect(props, limiterService, dimResolver, headerWriter);

            SampleService rawTarget = new SampleService();
            AspectJProxyFactory proxyFactory = new AspectJProxyFactory(rawTarget);
            proxyFactory.addAspect(aspect);
            SampleService proxied = proxyFactory.getProxy();

            // 场景 1：普通接口（全局 2 次 + 注解 5 次叠加）-> 第 1、2 次通过，第 3 次被全局拦下
            HandlerMethod stackedHandler = new HandlerMethod(rawTarget, SampleService.class.getMethod("stackedApi"));
            for (int i = 0; i < 2; i++) {
                MockHttpServletRequest req = createReq("/demo/stacked");
                MockHttpServletResponse res = new MockHttpServletResponse();
                RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req, res));
                assertThat(interceptor.preHandle(req, res, stackedHandler)).isTrue();
                assertThat(proxied.stackedApi()).isEqualTo("ok");
            }
            MockHttpServletRequest thirdReq = createReq("/demo/stacked");
            assertThatThrownBy(() -> interceptor.preHandle(thirdReq, new MockHttpServletResponse(), stackedHandler))
                    .isInstanceOf(RateLimitException.class);

            // 场景 2：ignoreGlobal=true 的高频轮询接口，即使全局配额已耗尽仍可放行（受自身 4 次/分管控）
            HandlerMethod highFreqHandler = new HandlerMethod(rawTarget, SampleService.class.getMethod("highFreqPolling"));
            for (int i = 0; i < 4; i++) {
                MockHttpServletRequest req = createReq("/demo/polling");
                MockHttpServletResponse res = new MockHttpServletResponse();
                RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req, res));
                assertThat(interceptor.preHandle(req, res, highFreqHandler)).isTrue();
                assertThat(proxied.highFreqPolling()).isEqualTo("pong");
            }
            assertThatThrownBy(proxied::highFreqPolling).isInstanceOf(RateLimitException.class);

            // 场景 3：YAML overrides 将注解 permits=1 调大为 3
            assertThat(proxied.overriddenApi()).isEqualTo("v1");
            assertThat(proxied.overriddenApi()).isEqualTo("v1");
            assertThat(proxied.overriddenApi()).isEqualTo("v1");
            assertThatThrownBy(proxied::overriddenApi).isInstanceOf(RateLimitException.class);

            // 场景 4：@RateLimits 细粒度（SPEL: 1次）优先于粗粒度（GLOBAL: 2次），对 alice 被拦后不应浪费 bob 的全局配额
            assertThat(proxied.sendMail(new MailReq("alice@test.com"))).isEqualTo("sent");
            assertThatThrownBy(() -> proxied.sendMail(new MailReq("alice@test.com")))
                    .isInstanceOf(RateLimitException.class)
                    .hasMessage("邮箱冷却中");
            // 若上面先扣了 GLOBAL，这里 bob 就只剩 0 次；因为细粒度优先，GLOBAL 仍剩余 1 次，bob 应成功
            assertThat(proxied.sendMail(new MailReq("bob@test.com"))).isEqualTo("sent");

            // 场景 5：CUSTOM 解析器正常生效
            assertThat(proxied.customTenantApi()).isEqualTo("tenant-ok");
            assertThatThrownBy(proxied::customTenantApi).isInstanceOf(RateLimitException.class);

            // 场景 6：ASYNC 分发（如 SSE 结束回调）、OPTIONS 与内置文档路径跳过全局拦截器
            MockHttpServletRequest asyncReq = createReq("/demo/stacked");
            asyncReq.setDispatcherType(DispatcherType.ASYNC);
            assertThat(interceptor.preHandle(asyncReq, new MockHttpServletResponse(), stackedHandler)).isTrue();

            MockHttpServletRequest optionsReq = new MockHttpServletRequest("OPTIONS", "/demo/stacked");
            assertThat(interceptor.preHandle(optionsReq, new MockHttpServletResponse(), stackedHandler)).isTrue();

            MockHttpServletRequest docReq = createReq("/doc.html");
            assertThat(interceptor.preHandle(docReq, new MockHttpServletResponse(), stackedHandler)).isTrue();
        }
    }

    private static MockHttpServletRequest createReq(String path) {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", path);
        req.setServletPath(path);
        req.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, path);
        return req;
    }

    public record MailReq(String email) {
    }

    public static class SampleService {

        @RateLimit(name = "demo:stacked", dimension = LimitDimension.USER, permits = 5, window = 60, unit = TimeUnit.SECONDS)
        public String stackedApi() {
            return "ok";
        }

        @RateLimit(name = "demo:polling", dimension = LimitDimension.IP, permits = 4, window = 60, unit = TimeUnit.SECONDS,
                ignoreGlobal = true, algorithm = RateLimitAlgorithm.FIXED_WINDOW)
        public String highFreqPolling() {
            return "pong";
        }

        @RateLimit(name = "demo:override", dimension = LimitDimension.GLOBAL, permits = 1, window = 60, unit = TimeUnit.SECONDS,
                algorithm = RateLimitAlgorithm.FIXED_WINDOW)
        public String overriddenApi() {
            return "v1";
        }

        @RateLimits({
                @RateLimit(name = "mail:global", dimension = LimitDimension.GLOBAL, permits = 2, window = 60,
                        algorithm = RateLimitAlgorithm.FIXED_WINDOW, message = "全站发信繁忙"),
                @RateLimit(name = "mail:email", dimension = LimitDimension.SPEL, key = "#p0.email", permits = 1, window = 60,
                        algorithm = RateLimitAlgorithm.SLIDING_WINDOW, message = "邮箱冷却中")
        })
        public String sendMail(MailReq req) {
            return "sent";
        }

        @RateLimit(name = "demo:custom", dimension = LimitDimension.CUSTOM, key = "tenantResolver", permits = 1, window = 60,
                algorithm = RateLimitAlgorithm.FIXED_WINDOW)
        public String customTenantApi() {
            return "tenant-ok";
        }
    }

}
