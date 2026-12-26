package com.cat.common.security;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResult;
import com.cat.common.security.config.SecurityAutoConfiguration;
import com.cat.common.security.filter.TokenAuthenticationFilter;
import com.cat.common.security.handler.JsonAccessDeniedHandler;
import com.cat.common.security.handler.JsonAuthenticationEntryPoint;
import com.cat.common.security.handler.SecurityExceptionHandler;
import com.cat.common.security.model.AuthCredential;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.spi.TokenAuthenticator;
import com.cat.common.security.util.SecurityUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * cat-common-security 认证过滤器、上下文工具与 401/403 处理器 L1 单元测试
 */
@DisplayName("cat-common-security 单元测试")
class SecurityCommonTest {

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("TokenAuthenticationFilter 应识别 Bearer Token 与 X-API-Key 并写入 SecurityContext")
    @SuppressWarnings("unchecked")
    void tokenFilterShouldAuthenticateBearerAndApiKey() throws Exception {
        LoginUser user = new LoginUser();
        user.setUserId(7);
        user.setUsername("alice");
        user.setAdmin(true);
        user.setRoleIds(List.of(1, 2));

        TokenAuthenticator authenticator = credential -> {
            if (credential.type() == AuthCredential.Type.BEARER_TOKEN
                    && "valid-jwt".equals(credential.value())) {
                return user;
            }
            if (credential.type() == AuthCredential.Type.API_KEY
                    && "sk-123".equals(credential.value())) {
                return user;
            }
            return null;
        };

        ObjectProvider<TokenAuthenticator> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(authenticator);
        TokenAuthenticationFilter filter = new TokenAuthenticationFilter(provider);
        FilterChain chain = mock(FilterChain.class);

        // 1. 大小写不敏感 Bearer Token
        MockHttpServletRequest bearerReq = new MockHttpServletRequest();
        bearerReq.addHeader(HttpHeaders.AUTHORIZATION, "bearer valid-jwt");
        filter.doFilter(bearerReq, new MockHttpServletResponse(), chain);
        assertThat(SecurityUtils.getUserId()).isEqualTo(7);
        assertThat(SecurityUtils.isAdmin()).isTrue();
        assertThat(SecurityUtils.getRoleIds()).containsExactly(1, 2);

        // 2. X-API-Key
        SecurityContextHolder.clearContext();
        MockHttpServletRequest apiKeyReq = new MockHttpServletRequest();
        apiKeyReq.addHeader("X-API-Key", "sk-123");
        filter.doFilter(apiKeyReq, new MockHttpServletResponse(), chain);
        assertThat(SecurityUtils.getLoginUser().getUsername()).isEqualTo("alice");

        // 3. 无效凭证或无凭证不写入上下文，但均必须放行至后续过滤链
        SecurityContextHolder.clearContext();
        MockHttpServletRequest invalidReq = new MockHttpServletRequest();
        invalidReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer invalid");
        filter.doFilter(invalidReq, new MockHttpServletResponse(), chain);
        assertThat(SecurityUtils.getLoginUserOrNull()).isNull();
        verify(chain, times(3)).doFilter(any(), any());
    }

    @Test
    @DisplayName("SecurityUtils 在未登录时应安全返回 null/empty 或抛出 401 业务异常")
    void securityUtilsShouldHandleUnauthenticatedAndAuthenticatedContexts() {
        assertThat(SecurityUtils.getLoginUserOrNull()).isNull();
        assertThat(SecurityUtils.getUserIdOrNull()).isNull();
        assertThat(SecurityUtils.isAdmin()).isFalse();
        assertThat(SecurityUtils.getRoleIds()).isEmpty();
        assertThatThrownBy(SecurityUtils::getLoginUser)
                .isInstanceOf(BaseBusinessException.class)
                .extracting("code").isEqualTo(401L);

        LoginUser normalUser = new LoginUser();
        normalUser.setUserId(99);
        normalUser.setAdmin(false);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(normalUser, null, List.of()));
        assertThat(SecurityUtils.getUserIdOrNull()).isEqualTo(99);
        assertThat(SecurityUtils.isAdmin()).isFalse();
        assertThat(SecurityUtils.getRoleIds()).isEmpty();
    }

    @Test
    @DisplayName("401/403 过滤器处理器、全局安全异常处理器与默认占位组件应返回规范状态与 JSON")
    void handlersAndDefaultBeansShouldReturnUnified401And403() throws Exception {
        ObjectMapper om = new ObjectMapper();
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/secret");

        // JsonAuthenticationEntryPoint
        MockHttpServletResponse res401 = new MockHttpServletResponse();
        new JsonAuthenticationEntryPoint(om).commence(req, res401, new BadCredentialsException("no token"));
        assertThat(res401.getStatus()).isEqualTo(401);
        assertThat(res401.getContentAsString()).contains("\"code\":401");

        // JsonAccessDeniedHandler
        MockHttpServletResponse res403 = new MockHttpServletResponse();
        new JsonAccessDeniedHandler(om).handle(req, res403, new AccessDeniedException("denied"));
        assertThat(res403.getStatus()).isEqualTo(403);
        assertThat(res403.getContentAsString()).contains("\"code\":403");

        // SecurityExceptionHandler
        SecurityExceptionHandler exHandler = new SecurityExceptionHandler();
        MockHttpServletResponse advice401 = new MockHttpServletResponse();
        HttpResult<?> r401 = exHandler.handleAuthentication(new BadCredentialsException("bad"), req, advice401);
        assertThat(advice401.getStatus()).isEqualTo(401);
        assertThat(r401.getCode()).isEqualTo(401L);

        MockHttpServletResponse advice403 = new MockHttpServletResponse();
        HttpResult<?> r403 = exHandler.handleAccessDenied(new AccessDeniedException("no perm"), req, advice403);
        assertThat(advice403.getStatus()).isEqualTo(403);
        assertThat(r403.getCode()).isEqualTo(403L);

        // SecurityAutoConfiguration 默认 PasswordEncoder & noopAuthenticationManager
        SecurityAutoConfiguration cfg = new SecurityAutoConfiguration();
        String encoded = cfg.passwordEncoder().encode("raw123");
        assertThat(cfg.passwordEncoder().matches("raw123", encoded)).isTrue();
        assertThatThrownBy(() -> cfg.noopAuthenticationManager().authenticate(mock(Authentication.class)))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    @DisplayName("SecurityUtils.createSecurityContext 与 runWithLoginUser 应在正常、异常及嵌套场景安全绑定和恢复上下文")
    void securityUtilsPropagationHelpersShouldBindAndRestoreSafely() {
        assertThat(SecurityUtils.createSecurityContext(null).getAuthentication()).isNull();

        LoginUser user = new LoginUser()
                .setUserId(7)
                .setUsername("alice")
                .setNickname("爱丽丝")
                .setAdmin(true)
                .setRoleIds(List.of(1, 2))
                .setOrgIds(List.of(10));

        // 1. 空白线程执行完成后自动清空上下文
        String result = SecurityUtils.runWithLoginUser(user, () -> {
            assertThat(SecurityUtils.getUserId()).isEqualTo(7);
            assertThat(SecurityUtils.isAdmin()).isTrue();
            return SecurityUtils.getLoginUser().getUsername();
        });
        assertThat(result).isEqualTo("alice");
        assertThat(SecurityUtils.getLoginUserOrNull()).isNull();

        // 2. 抛异常后仍清空上下文
        assertThatThrownBy(() -> SecurityUtils.runWithLoginUser(user, () -> {
            assertThat(SecurityUtils.getUserId()).isEqualTo(7);
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(SecurityUtils.getLoginUserOrNull()).isNull();

        // 3. 嵌套切换（含 null 清空态）结束后恢复外层上下文
        LoginUser outer = new LoginUser().setUserId(1).setUsername("outer");
        SecurityContextHolder.setContext(SecurityUtils.createSecurityContext(outer));
        AtomicReference<Integer> insideNull = new AtomicReference<>(-1);
        SecurityUtils.runWithLoginUser(user, () -> {
            assertThat(SecurityUtils.getUserId()).isEqualTo(7);
            SecurityUtils.runWithLoginUser(null, () -> {
                insideNull.set(SecurityUtils.getUserIdOrNull());
                return null;
            });
            assertThat(SecurityUtils.getUserId()).isEqualTo(7);
            return null;
        });
        assertThat(insideNull.get()).isNull();
        assertThat(SecurityUtils.getUserId()).isEqualTo(1);
    }

}
