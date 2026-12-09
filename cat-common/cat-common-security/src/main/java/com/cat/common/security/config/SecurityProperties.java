package com.cat.common.security.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 安全鉴权配置属性
 */
@Data
@ConfigurationProperties(prefix = "cat.security")
public class SecurityProperties {

    /**
     * 是否启用接口鉴权（关闭时仅解析已有 Token，不拦截接口访问，方便前期联调）
     */
    private boolean enabled = true;

    /**
     * 业务自定义白名单路径（自动与内置白名单 doc.html / v3/api-docs / webjars / actuator/health 合并）
     */
    private List<String> whitelist = new ArrayList<>();

}
