package com.cat.common.security.spi;

import com.cat.common.security.model.LoginUser;

/**
 * 动态接口授权 SPI（可选）。
 * <p>
 * 若容器中存在此 Bean，则除白名单外的所有请求均交由此接口裁决；
 * 若未提供此 Bean，则自动退化为「白名单外需已登录即可访问」。
 */
@FunctionalInterface
public interface EndpointAuthorizer {

    /**
     * 判断当前请求是否有权访问目标接口。
     *
     * @param loginUser   当前登录用户（未登录/匿名请求时为 {@code null}）
     * @param serviceName 当前服务名（spring.application.name）
     * @param method      HTTP 方法（GET / POST 等）
     * @param path        请求路径（ServletPath）
     * @return true 放行，false 拒绝（未登录自动回 401，已登录自动回 403）
     */
    boolean isAllowed(LoginUser loginUser, String serviceName, String method, String path);

}
