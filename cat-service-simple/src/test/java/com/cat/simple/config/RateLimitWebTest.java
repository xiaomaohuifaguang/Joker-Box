package com.cat.simple.config;

import com.cat.common.exception.RateLimitException;
import com.cat.common.model.response.HttpResult;
import com.cat.common.ratelimit.annotation.RateLimit;
import com.cat.common.ratelimit.config.RateLimitAutoConfiguration;
import com.cat.common.ratelimit.enums.LimitDimension;
import com.cat.common.ratelimit.enums.RateLimitAlgorithm;
import com.cat.common.security.config.SecurityAutoConfiguration;
import com.cat.common.web.config.WebAutoConfiguration;
import com.cat.simple.support.TestSecuritySupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 限流底座在 Spring MVC 完整链路下的 L1 切片测试：
 * 验证全局默认限流返回 X-RateLimit-* 响应头、超限时经 GlobalExceptionHandler 输出 HTTP 429 与 Retry-After，
 * 以及 @RateLimit(ignoreGlobal = true) 显式放宽全局限流。
 */
@ActiveProfiles("test")
@WebMvcTest(controllers = RateLimitWebTest.DemoRateLimitController.class)
@Import(RateLimitWebTest.TestConfig.class)
@ImportAutoConfiguration({WebAutoConfiguration.class, SecurityAutoConfiguration.class, RateLimitAutoConfiguration.class})
@TestPropertySource(properties = {
        "cat.ratelimit.enabled=true",
        "cat.ratelimit.mode=local",
        "cat.ratelimit.write-headers=true",
        "cat.ratelimit.global-rules[0].name=global-default",
        "cat.ratelimit.global-rules[0].path-patterns[0]=/**",
        "cat.ratelimit.global-rules[0].dimension=USER_OR_IP",
        "cat.ratelimit.global-rules[0].permits=2",
        "cat.ratelimit.global-rules[0].window=60s",
        "cat.ratelimit.global-rules[0].algorithm=FIXED_WINDOW"
})
@DisplayName("限流 Web 拦截器与 429 响应切片测试")
class RateLimitWebTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("全局默认限流应在放行时输出 X-RateLimit-* 响应头，超限时返回 HTTP 429 与 Retry-After")
    void globalDefaultLimitShouldReturnHeadersAnd429WhenExceeded() throws Exception {
        // 第 1、2 次放行
        mockMvc.perform(get("/rl-demo/normal").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(header().string(RateLimitException.HEADER_LIMIT, "2"))
                .andExpect(header().string(RateLimitException.HEADER_REMAINING, "1"))
                .andExpect(jsonPath("$.code").value(200));

        mockMvc.perform(get("/rl-demo/normal").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(header().string(RateLimitException.HEADER_REMAINING, "0"))
                .andExpect(jsonPath("$.code").value(200));

        // 第 3 次触发 HTTP 429
        mockMvc.perform(get("/rl-demo/normal").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(RateLimitException.HEADER_LIMIT, "2"))
                .andExpect(header().string(RateLimitException.HEADER_REMAINING, "0"))
                .andExpect(header().exists(RateLimitException.HEADER_RETRY_AFTER))
                .andExpect(jsonPath("$.code").value(429));

        // 标注 ignoreGlobal=true 的接口可跳过已耗尽的全局配额，按自身 3 次/分规则放行
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/rl-demo/relaxed").with(TestSecuritySupport.asDefaultUser()))
                    .andExpect(status().isOk())
                    .andExpect(header().string(RateLimitException.HEADER_LIMIT, "3"))
                    .andExpect(jsonPath("$.code").value(200));
        }

        // 超过自身 3 次配额后被 AOP 拦截返回 429
        mockMvc.perform(get("/rl-demo/relaxed").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(429))
                .andExpect(jsonPath("$.msg").value("高频接口触发独立限流"));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAspectJAutoProxy
    @Import(DemoRateLimitController.class)
    static class TestConfig {
    }

    @RestController
    static class DemoRateLimitController {

        @GetMapping("/rl-demo/normal")
        public HttpResult<String> normal() {
            return HttpResult.back("ok");
        }

        @RateLimit(
                name = "rl-demo:relaxed",
                dimension = LimitDimension.USER,
                permits = 3,
                window = 60,
                unit = TimeUnit.SECONDS,
                algorithm = RateLimitAlgorithm.FIXED_WINDOW,
                ignoreGlobal = true,
                message = "高频接口触发独立限流"
        )
        @GetMapping("/rl-demo/relaxed")
        public HttpResult<String> relaxed() {
            return HttpResult.back("relaxed-ok");
        }
    }

}
