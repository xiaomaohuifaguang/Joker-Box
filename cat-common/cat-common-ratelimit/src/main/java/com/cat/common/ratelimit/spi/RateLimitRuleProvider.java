package com.cat.common.ratelimit.spi;

import com.cat.common.ratelimit.config.RateLimitProperties;

import java.util.List;

/**
 * HTTP 路径/全局限流规则提供者 SPI。
 * <p>
 * 默认实现直接读取 {@code cat.ratelimit.global-rules} YAML 配置；后续如需接入数据库/管理后台动态规则，
 * 只需在业务服务注册自定义 {@link RateLimitRuleProvider} Bean 即可无缝替换。
 */
@FunctionalInterface
public interface RateLimitRuleProvider {

    /**
     * 返回当前生效的全局/路径限流规则列表
     */
    List<RateLimitProperties.GlobalRule> getGlobalRules();

}
