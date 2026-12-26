package com.cat.common.security.util;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.security.model.LoginUser;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 当前登录用户上下文工具类
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    /**
     * 基于 {@link LoginUser} 构建独立的 Spring Security {@link SecurityContext}。
     * <p>
     * 传入 {@code null} 时返回空上下文（未认证状态）。
     */
    public static SecurityContext createSecurityContext(LoginUser loginUser) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        if (loginUser != null) {
            List<SimpleGrantedAuthority> authorities = loginUser.getRoleIds() == null
                    ? Collections.emptyList()
                    : loginUser.getRoleIds().stream()
                            .filter(Objects::nonNull)
                            .map(roleId -> new SimpleGrantedAuthority(String.valueOf(roleId)))
                            .toList();
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(loginUser, null, authorities);
            context.setAuthentication(authentication);
        }
        return context;
    }

    /**
     * 在指定的 {@link LoginUser} 安全上下文中执行操作，并在结束（含异常）后恢复原上下文或清空，防止线程池串号。
     */
    public static <T> T runWithLoginUser(LoginUser loginUser, Supplier<T> action) {
        Objects.requireNonNull(action, "action 不能为空");
        SecurityContext previous = SecurityContextHolder.getContext();
        try {
            SecurityContextHolder.setContext(createSecurityContext(loginUser));
            return action.get();
        } finally {
            if (previous != null && previous.getAuthentication() != null) {
                SecurityContextHolder.setContext(previous);
            } else {
                SecurityContextHolder.clearContext();
            }
        }
    }

    /**
     * 获取当前登录用户（未登录时返回 null）
     */
    public static LoginUser getLoginUserOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        Object principal = authentication.getPrincipal();
        return principal instanceof LoginUser loginUser ? loginUser : null;
    }

    /**
     * 获取当前登录用户（未登录直接抛出 401 业务异常）
     */
    public static LoginUser getLoginUser() {
        LoginUser loginUser = getLoginUserOrNull();
        if (loginUser == null) {
            throw new BaseBusinessException(HttpResultStatus.UNAUTHORIZED, "未获取到登录用户");
        }
        return loginUser;
    }

    /**
     * 获取当前登录用户 ID（未登录直接抛出 401 业务异常）
     */
    public static Integer getUserId() {
        return getLoginUser().getUserId();
    }

    /**
     * 获取当前登录用户 ID（未登录时返回 null）
     */
    public static Integer getUserIdOrNull() {
        LoginUser loginUser = getLoginUserOrNull();
        return loginUser == null ? null : loginUser.getUserId();
    }

    /**
     * 判断当前登录用户是否拥有管理员权限（未登录时返回 false）
     */
    public static boolean isAdmin() {
        LoginUser loginUser = getLoginUserOrNull();
        return loginUser != null && loginUser.isAdmin();
    }

    /**
     * 获取当前登录用户角色 ID 列表（未登录或无角色时返回空列表）
     */
    public static List<Integer> getRoleIds() {
        LoginUser loginUser = getLoginUserOrNull();
        if (loginUser == null || loginUser.getRoleIds() == null) {
            return Collections.emptyList();
        }
        return loginUser.getRoleIds();
    }

}
