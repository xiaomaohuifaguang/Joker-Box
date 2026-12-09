package com.cat.simple.auth.security;

import com.cat.common.security.model.AuthCredential;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.spi.TokenAuthenticator;
import com.cat.simple.auth.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 本地认证 SPI 实现：负责将 Bearer JWT 凭证解析为标准化 {@link LoginUser}。
 * <p>
 * 后续若接入 API-Key 认证或拆出独立鉴权中心，只需扩展或替换此 Bean 即可。
 */
@Component
@RequiredArgsConstructor
public class LocalTokenAuthenticator implements TokenAuthenticator {

    private final AuthService authService;

    @Override
    public LoginUser authenticate(AuthCredential credential) {
        if (credential == null || !StringUtils.hasText(credential.value())) {
            return null;
        }
        return switch (credential.type()) {
            case BEARER_TOKEN -> authService.verifyToken(credential.value());
            case API_KEY -> null;
        };
    }

}
