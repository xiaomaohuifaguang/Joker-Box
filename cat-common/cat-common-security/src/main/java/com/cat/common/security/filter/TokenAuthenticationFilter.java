package com.cat.common.security.filter;

import com.cat.common.security.model.AuthCredential;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.spi.TokenAuthenticator;
import com.cat.common.security.util.SecurityUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.lang.NonNull;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 无状态凭证认证过滤器（统一识别 Authorization: Bearer Token 与 X-API-Key）
 */
public class TokenAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String API_KEY_HEADER = "X-API-Key";

    private final ObjectProvider<TokenAuthenticator> authenticatorProvider;

    public TokenAuthenticationFilter(ObjectProvider<TokenAuthenticator> authenticatorProvider) {
        this.authenticatorProvider = authenticatorProvider;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        AuthCredential credential = extractCredential(request);
        if (credential != null) {
            TokenAuthenticator authenticator = authenticatorProvider.getIfAvailable();
            if (authenticator != null) {
                LoginUser loginUser = authenticator.authenticate(credential);
                if (loginUser != null) {
                    SecurityContextHolder.setContext(SecurityUtils.createSecurityContext(loginUser));
                }
            }
        }
        filterChain.doFilter(request, response);
    }

    private AuthCredential extractCredential(HttpServletRequest request) {
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (StringUtils.hasText(authHeader)
                && authHeader.length() > BEARER_PREFIX.length()
                && authHeader.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            String token = authHeader.substring(BEARER_PREFIX.length()).trim();
            if (StringUtils.hasText(token)) {
                return AuthCredential.bearerToken(token);
            }
        }

        String apiKey = request.getHeader(API_KEY_HEADER);
        if (StringUtils.hasText(apiKey)) {
            return AuthCredential.apiKey(apiKey.trim());
        }
        return null;
    }

}
