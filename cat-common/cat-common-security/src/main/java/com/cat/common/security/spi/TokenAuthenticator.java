package com.cat.common.security.spi;

import com.cat.common.security.model.AuthCredential;
import com.cat.common.security.model.LoginUser;

/**
 * 认证 SPI 接口：负责将请求凭证解析为 {@link LoginUser}。
 * <p>
 * 单体阶段由业务服务的 auth 模块提供本地实现（JWT + Redis）；
 * 未来拆出独立鉴权中心后，下游微服务只需替换为远程校验实现，业务代码零改动。
 */
@FunctionalInterface
public interface TokenAuthenticator {

    /**
     * 校验凭证并返回当前登录用户；凭证无效、过期或未识别时返回 {@code null}。
     */
    LoginUser authenticate(AuthCredential credential);

}
