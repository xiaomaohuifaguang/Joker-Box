package com.cat.simple.auth.util;

import com.cat.simple.auth.config.AuthProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * JwtTokenProvider L1 纯单元测试：覆盖密钥初始化校验、签发/验签、Bearer 剥离、非法/篡改令牌与非法过期时间。
 */
@DisplayName("JwtTokenProvider JWT 组件单元测试")
class JwtTokenProviderTest {

    private static final String TEST_SECRET = Base64.getEncoder()
            .encodeToString("joker-box-unit-test-hmac-sha256-secret-key-32bytes!".getBytes(StandardCharsets.UTF_8));

    private JwtTokenProvider provider;

    @BeforeEach
    void setUp() {
        AuthProperties props = new AuthProperties();
        props.setJwtSecret(TEST_SECRET);
        provider = new JwtTokenProvider(props);
        provider.init();
    }

    @Test
    @DisplayName("未配置 jwtSecret 时 init 应快速失败抛出 IllegalStateException")
    void initShouldFailWhenSecretBlank() {
        AuthProperties emptyProps = new AuthProperties();
        JwtTokenProvider unconfigured = new JwtTokenProvider(emptyProps);

        assertThatThrownBy(unconfigured::init)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cat.auth.jwt-secret");
    }

    @Test
    @DisplayName("签发 JWT 必须拒绝 <=0 的过期时间，合法签发后应能正确解析 userId/username/jti 与 Bearer 前缀")
    void createAndParseTokenShouldWorkAndRejectNonPositiveExpiry() {
        assertThatThrownBy(() -> provider.createToken(1, "admin", 0L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> provider.createToken(1, "admin", -10L))
                .isInstanceOf(IllegalArgumentException.class);

        JwtTokenProvider.IssuedToken issued = provider.createToken(1001, "alice", 3600L);
        assertThat(issued.token()).isNotBlank();
        assertThat(issued.jti()).isNotBlank();
        assertThat(issued.expireAtMillis()).isGreaterThan(System.currentTimeMillis());

        JwtTokenProvider.JwtPayload parsed = provider.parseToken("Bearer " + issued.token());
        assertThat(parsed).isNotNull();
        assertThat(parsed.userId()).isEqualTo(1001);
        assertThat(parsed.username()).isEqualTo("alice");
        assertThat(parsed.jti()).isEqualTo(issued.jti());
        assertThat(parsed.expiration()).isNotNull();
        assertThat(provider.isTokenValid("bearer " + issued.token())).isTrue();
    }

    @Test
    @DisplayName("空串、畸形或被篡改签名的 JWT 应返回 null / false")
    void parseTokenShouldReturnNullForInvalidOrTamperedTokens() {
        JwtTokenProvider.IssuedToken issued = provider.createToken(1001, "alice", 3600L);
        String tampered = issued.token().substring(0, issued.token().length() - 3) + "xxx";

        assertThat(provider.parseToken(null)).isNull();
        assertThat(provider.parseToken("   ")).isNull();
        assertThat(provider.parseToken("not.a.jwt")).isNull();
        assertThat(provider.parseToken(tampered)).isNull();
        assertThat(provider.isTokenValid(tampered)).isFalse();
        assertThat(provider.stripBearerPrefix("  plain-token  ")).isEqualTo("plain-token");
        assertThat(provider.stripBearerPrefix(null)).isNull();
    }

}
