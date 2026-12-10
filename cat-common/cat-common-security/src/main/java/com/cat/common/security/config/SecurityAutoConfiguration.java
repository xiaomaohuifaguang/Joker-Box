package com.cat.common.security.config;

import com.cat.common.security.filter.TokenAuthenticationFilter;
import com.cat.common.security.handler.JsonAccessDeniedHandler;
import com.cat.common.security.handler.JsonAuthenticationEntryPoint;
import com.cat.common.security.handler.SecurityExceptionHandler;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.spi.EndpointAuthorizer;
import com.cat.common.security.spi.TokenAuthenticator;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 安全鉴权自动配置（无状态 Token / API-Key 认证 + 可选动态路径授权）
 */
@AutoConfiguration(before = {
        org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration.class,
        UserDetailsServiceAutoConfiguration.class
})
@ConditionalOnClass(SecurityFilterChain.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(SecurityProperties.class)
@EnableMethodSecurity
public class SecurityAutoConfiguration {

    private static final List<String> DEFAULT_WHITELIST = List.of(
            "/doc.html",
            "/webjars/**",
            "/favicon.ico",
            "/v3/api-docs/**",
            "/actuator/health",
            "/error"
    );

    @Bean
    @ConditionalOnMissingBean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 占位 AuthenticationManager，阻止 Spring Boot 自动创建默认随机密码的 InMemoryUserDetailsManager
     */
    @Bean
    @ConditionalOnMissingBean
    public AuthenticationManager noopAuthenticationManager() {
        return authentication -> {
            throw new BadCredentialsException("Unsupported authentication type");
        };
    }

    @Bean
    @ConditionalOnMissingBean
    public SecurityExceptionHandler securityExceptionHandler() {
        return new SecurityExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    public SecurityFilterChain catSecurityFilterChain(HttpSecurity http,
                                                      SecurityProperties properties,
                                                      ObjectProvider<TokenAuthenticator> authenticatorProvider,
                                                      ObjectProvider<EndpointAuthorizer> authorizerProvider,
                                                      ObjectProvider<ObjectMapper> objectMapperProvider,
                                                      @Value("${spring.application.name:}") String serviceName) throws Exception {
        ObjectMapper objectMapper = objectMapperProvider.getIfAvailable(ObjectMapper::new);
        TokenAuthenticationFilter tokenFilter = new TokenAuthenticationFilter(authenticatorProvider);

        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(tokenFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(new JsonAuthenticationEntryPoint(objectMapper))
                        .accessDeniedHandler(new JsonAccessDeniedHandler(objectMapper))
                );

        if (!properties.isEnabled()) {
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
            return http.build();
        }

        Set<String> whitelist = new LinkedHashSet<>(DEFAULT_WHITELIST);
        if (properties.getWhitelist() != null) {
            whitelist.addAll(properties.getWhitelist());
        }

        EndpointAuthorizer authorizer = authorizerProvider.getIfAvailable();
        http.authorizeHttpRequests(auth -> {
            // 首次 REQUEST 已严格鉴权；放行 Servlet 内部 ASYNC（如 SSE 完成/超时）与 ERROR 分发，避免无状态模式下误报 401/403
            auth.dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll();
            auth.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll();
            auth.requestMatchers(whitelist.toArray(String[]::new)).permitAll();
            if (authorizer != null) {
                auth.anyRequest().access((authenticationSupplier, context) -> {
                    Authentication authentication = authenticationSupplier.get();
                    LoginUser loginUser = (authentication != null
                            && authentication.isAuthenticated()
                            && authentication.getPrincipal() instanceof LoginUser user) ? user : null;
                    HttpServletRequest request = context.getRequest();
                    boolean allowed = authorizer.isAllowed(
                            loginUser, serviceName, request.getMethod(), request.getServletPath());
                    return new AuthorizationDecision(allowed);
                });
            } else {
                auth.anyRequest().authenticated();
            }
        });

        return http.build();
    }

}
