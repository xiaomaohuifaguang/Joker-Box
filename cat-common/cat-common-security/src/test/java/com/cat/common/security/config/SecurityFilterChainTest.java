package com.cat.common.security.config;

import com.cat.common.model.response.HttpResult;
import com.cat.common.security.model.AuthCredential;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.spi.EndpointAuthorizer;
import com.cat.common.security.spi.TokenAuthenticator;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.HttpHeaders;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SecurityAutoConfiguration.catSecurityFilterChain 全链路过滤器链 L1 测试：
 * 覆盖开关关闭、默认与自定义白名单、OPTIONS 预检、无/有 EndpointAuthorizer 下的 200/401/403 行为。
 */
@DisplayName("SecurityAutoConfiguration FilterChain 过滤器链测试")
class SecurityFilterChainTest {

    private final WebApplicationContextRunner webRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    SecurityAutoConfiguration.class,
                    org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration.class,
                    SecurityFilterAutoConfiguration.class,
                    DispatcherServletAutoConfiguration.class,
                    WebMvcAutoConfiguration.class,
                    HttpMessageConvertersAutoConfiguration.class,
                    JacksonAutoConfiguration.class
            ))
            .withUserConfiguration(DummyController.class);

    @Test
    @DisplayName("cat.security.enabled=false 时应放行所有请求")
    void shouldPermitAllWhenSecurityDisabled() {
        webRunner
                .withPropertyValues("cat.security.enabled=false")
                .run(context -> {
                    MockMvc mvc = buildMockMvc(context);
                    mvc.perform(get("/api/secure"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.data").value("secure"));
                });
    }

    @Test
    @DisplayName("未提供 EndpointAuthorizer 时：白名单与 OPTIONS 放行，其余路径未登录返回 401、带合法 Token 返回 200")
    void shouldEnforceWhitelistAndAuthenticationWithoutCustomAuthorizer() {
        webRunner
                .withPropertyValues(
                        "cat.security.enabled=true",
                        "cat.security.whitelist[0]=/public/**"
                )
                .withBean(TokenAuthenticator.class, () -> stubAuthenticator())
                .run(context -> {
                    MockMvc mvc = buildMockMvc(context);

                    // 默认白名单 + 自定义白名单 + OPTIONS 放行
                    mvc.perform(get("/actuator/health")).andExpect(status().isOk());
                    mvc.perform(get("/public/ping")).andExpect(status().isOk());
                    mvc.perform(options("/api/secure")).andExpect(status().isOk());

                    // 受保护路径未登录 -> 401 JSON
                    mvc.perform(get("/api/secure"))
                            .andExpect(status().isUnauthorized())
                            .andExpect(jsonPath("$.code").value(401));

                    // 带合法 Bearer Token -> 200
                    mvc.perform(get("/api/secure")
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer ok-token"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.data").value("secure"));
                });
    }

    @Test
    @DisplayName("提供 EndpointAuthorizer 时：未登录拒绝返回 401，已登录但授权拒绝返回 403，授权通过返回 200")
    void shouldDelegateToEndpointAuthorizerAndDistinguish401From403() {
        EndpointAuthorizer authorizer = (loginUser, serviceName, method, path) ->
                loginUser != null && "joker-box".equals(serviceName) && "/api/allowed".equals(path);

        webRunner
                .withPropertyValues(
                        "spring.application.name=joker-box",
                        "cat.security.enabled=true"
                )
                .withBean(TokenAuthenticator.class, () -> stubAuthenticator())
                .withBean(EndpointAuthorizer.class, () -> authorizer)
                .run(context -> {
                    MockMvc mvc = buildMockMvc(context);

                    // 未登录访问受限接口 -> 401
                    mvc.perform(get("/api/secure").servletPath("/api/secure"))
                            .andExpect(status().isUnauthorized())
                            .andExpect(jsonPath("$.code").value(401));

                    // 已登录但无路径权限 -> 403
                    mvc.perform(get("/api/secure")
                                    .servletPath("/api/secure")
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer ok-token"))
                            .andExpect(status().isForbidden())
                            .andExpect(jsonPath("$.code").value(403));

                    // 已登录且命中授权路径 -> 200
                    mvc.perform(get("/api/allowed")
                                    .servletPath("/api/allowed")
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer ok-token"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.data").value("allowed"));

                    // Servlet 内部 ASYNC 二次分发（如 SSE complete）在无状态模式下无 Authorization 头也应放行，不误报 401/403
                    mvc.perform(get("/api/secure")
                                    .servletPath("/api/secure")
                                    .with(req -> {
                                        req.setDispatcherType(DispatcherType.ASYNC);
                                        return req;
                                    }))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.data").value("secure"));
                });
    }

    private static MockMvc buildMockMvc(WebApplicationContext context) {
        Filter securityFilter = context.getBean("springSecurityFilterChain", FilterChainProxy.class);
        return MockMvcBuilders.webAppContextSetup(context)
                .addFilters(securityFilter)
                .build();
    }

    private static TokenAuthenticator stubAuthenticator() {
        return credential -> {
            if (credential.type() == AuthCredential.Type.BEARER_TOKEN && "ok-token".equals(credential.value())) {
                LoginUser user = new LoginUser();
                user.setUserId(1);
                user.setUsername("tester");
                user.setRoleIds(List.of(1));
                return user;
            }
            return null;
        };
    }

    @RestController
    static class DummyController {
        @GetMapping("/actuator/health")
        public HttpResult<String> health() {
            return HttpResult.back("UP");
        }

        @GetMapping("/public/ping")
        public HttpResult<String> ping() {
            return HttpResult.back("pong");
        }

        @GetMapping("/api/secure")
        public HttpResult<String> secure() {
            return HttpResult.back("secure");
        }

        @GetMapping("/api/allowed")
        public HttpResult<String> allowed() {
            return HttpResult.back("allowed");
        }
    }

}
