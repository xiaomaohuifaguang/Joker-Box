package com.cat.simple.support;

import com.cat.common.security.model.LoginUser;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 测试安全上下文辅助工具：统一构造 {@link LoginUser}、纯单测上下文与 {@code MockMvc} 鉴权请求处理器。
 */
public final class TestSecuritySupport {

    private TestSecuritySupport() {
    }

    public static LoginUser defaultUser() {
        return user(1001, "alice", "爱丽丝", List.of(2), List.of(10), false);
    }

    public static LoginUser adminUser() {
        return user(1, "admin", "系统管理员", List.of(1), List.of(1), true);
    }

    public static LoginUser user(Integer userId,
                                 String username,
                                 String nickname,
                                 List<Integer> roleIds,
                                 List<Integer> orgIds,
                                 boolean admin) {
        return new LoginUser()
                .setUserId(userId)
                .setUsername(username)
                .setNickname(nickname)
                .setRoleIds(roleIds == null ? Collections.emptyList() : roleIds)
                .setOrgIds(orgIds == null ? Collections.emptyList() : orgIds)
                .setAdmin(admin);
    }

    public static Authentication toAuthentication(LoginUser loginUser) {
        List<SimpleGrantedAuthority> authorities = loginUser.getRoleIds() == null
                ? Collections.emptyList()
                : loginUser.getRoleIds().stream()
                        .filter(Objects::nonNull)
                        .map(roleId -> new SimpleGrantedAuthority(String.valueOf(roleId)))
                        .toList();
        return new UsernamePasswordAuthenticationToken(loginUser, null, authorities);
    }

    /**
     * 用于纯单元测试：将指定用户写入 {@link SecurityContextHolder}（务必在 {@code @AfterEach} 中调用 {@link #clear()}）
     */
    public static void setCurrentUser(LoginUser loginUser) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(toAuthentication(loginUser));
        SecurityContextHolder.setContext(context);
    }

    public static void clear() {
        SecurityContextHolder.clearContext();
    }

    /**
     * 用于 {@code MockMvc}：以指定 {@link LoginUser} 身份发起请求
     */
    public static RequestPostProcessor asUser(LoginUser loginUser) {
        return SecurityMockMvcRequestPostProcessors.authentication(toAuthentication(loginUser));
    }

    public static RequestPostProcessor asDefaultUser() {
        return asUser(defaultUser());
    }

    public static RequestPostProcessor asAdmin() {
        return asUser(adminUser());
    }

}
