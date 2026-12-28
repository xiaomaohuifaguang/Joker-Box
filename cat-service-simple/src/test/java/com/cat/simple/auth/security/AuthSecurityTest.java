package com.cat.simple.auth.security;

import com.cat.common.security.model.AuthCredential;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.auth.service.AuthService;
import com.cat.simple.config.SecurityBeanConfig;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.service.RoleService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 本地安全 SPI 与密码编码器 L1 纯单元测试：覆盖 LocalTokenAuthenticator、LocalEndpointAuthorizer 与 SecurityBeanConfig。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("本地安全 SPI 与密码编码器单元测试")
class AuthSecurityTest {

    @Mock
    private AuthService authService;

    @Mock
    private RoleService roleService;

    @Test
    @DisplayName("LocalTokenAuthenticator 应仅放行 Bearer Token 并委派 verifyToken，空凭证与 API-Key 返回 null")
    void tokenAuthenticatorShouldHandleBearerApiKeyAndBlankCredentials() {
        LocalTokenAuthenticator authenticator = new LocalTokenAuthenticator(authService);
        LoginUser user = TestSecuritySupport.defaultUser();
        when(authService.verifyToken("jwt-123")).thenReturn(user);

        assertThat(authenticator.authenticate(null)).isNull();
        assertThat(authenticator.authenticate(AuthCredential.bearerToken("   "))).isNull();
        assertThat(authenticator.authenticate(AuthCredential.apiKey("k-1"))).isNull();
        assertThat(authenticator.authenticate(AuthCredential.bearerToken("jwt-123"))).isSameAs(user);
    }

    @Test
    @DisplayName("LocalEndpointAuthorizer 应对已登录用户的自服务路径直接放行，其余路径委派 RoleService.allow")
    void endpointAuthorizerShouldPermitSelfPathsForAuthenticatedAndDelegateOthers() {
        LocalEndpointAuthorizer authorizer = new LocalEndpointAuthorizer(roleService);
        LoginUser user = TestSecuritySupport.defaultUser();

        // 已登录访问自服务路径与表单/组织基础读接口直接放行
        assertThat(authorizer.isAllowed(user, "joker-box", "GET", "/auth/userInfo")).isTrue();
        assertThat(authorizer.isAllowed(user, "joker-box", "POST", "/auth/logout")).isTrue();
        assertThat(authorizer.isAllowed(user, "joker-box", "GET", "/org/getOrgTree")).isTrue();
        assertThat(authorizer.isAllowed(user, "joker-box", "POST", "/org/selectorInitByIds")).isTrue();
        assertThat(authorizer.isAllowed(user, "joker-box", "POST", "/user/selectorByScope")).isTrue();
        assertThat(authorizer.isAllowed(user, "joker-box", "POST", "/user/selectorInitByIds")).isTrue();
        assertThat(authorizer.isAllowed(user, "joker-box", "GET", "/dynamicForm/fieldTypes")).isTrue();
        assertThat(authorizer.isAllowed(user, "joker-box", "POST", "/dynamicForm/custom/action")).isTrue();
        verifyNoInteractions(roleService);

        // 内部超管直放，不查 RoleService
        LoginUser superAdmin = TestSecuritySupport.adminUser();
        assertThat(authorizer.isAllowed(superAdmin, "joker-box", "POST", "/any/path")).isTrue();
        verifyNoInteractions(roleService);

        // 未登录访问自服务路径不直放，仍委派 RoleService.allow（支持 FRONT PUBLIC）
        when(roleService.allow((LoginUser) null, "joker-box", "/auth/userInfo")).thenReturn(false);
        assertThat(authorizer.isAllowed(null, "joker-box", "GET", "/auth/userInfo")).isFalse();

        // 普通路径委派 RoleService.allow
        when(roleService.allow(user, "joker-box", "/user/queryPage")).thenReturn(true);
        assertThat(authorizer.isAllowed(user, "joker-box", "POST", "/user/queryPage")).isTrue();
        verify(roleService).allow(user, "joker-box", "/user/queryPage");
    }

    @Test
    @DisplayName("SecurityBeanConfig 的固定盐 SHA-256 PasswordEncoder 应具备确定性哈希与安全比对")
    void passwordEncoderShouldEncodeDeterministicallyAndMatchSafely() {
        PasswordEncoder encoder = new SecurityBeanConfig().passwordEncoder();

        assertThatThrownBy(() -> encoder.encode(null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(encoder.matches(null, "abc")).isFalse();
        assertThat(encoder.matches("12345678", null)).isFalse();

        String hash1 = encoder.encode("12345678");
        String hash2 = encoder.encode("12345678");
        assertThat(hash1).hasSize(64).isEqualTo(hash2);
        assertThat(encoder.matches("12345678", hash1)).isTrue();
        assertThat(encoder.matches("12345678", hash1.toUpperCase())).isTrue();
        assertThat(encoder.matches("wrong-pass", hash1)).isFalse();
    }

}
