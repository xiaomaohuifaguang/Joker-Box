package com.cat.simple.log.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Web 请求审计日志配置
 */
@Data
@Component
@ConfigurationProperties(prefix = "cat.web-log")
public class WebLogProperties {

    /**
     * 是否开启接口审计日志切面（默认开启）
     */
    private boolean enabled = true;

    /**
     * 请求/响应参数最大落库字符长度（超出自动截断）
     */
    private int maxLength = 2000;

    /**
     * 不记录审计日志的路径模式（Ant 风格），默认跳过审计日志查询自身与头像流下载
     */
    private List<String> excludePaths = new ArrayList<>(List.of(
            "/webLog/**",
            "/auth/avatar"
    ));

}
