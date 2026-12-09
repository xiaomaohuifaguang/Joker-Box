package com.cat.common.security.util;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.security.model.LoginUser;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.List;

/**
 * 当前登录用户上下文工具类
 */
public final class SecurityUtils {

    private SecurityUtils() {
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
