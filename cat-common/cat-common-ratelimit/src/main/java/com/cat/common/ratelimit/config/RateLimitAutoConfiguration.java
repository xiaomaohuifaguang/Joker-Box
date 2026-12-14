package com.cat.common.ratelimit.config;

import com.cat.common.ratelimit.aop.RateLimitAspect;
import com.cat.common.ratelimit.engine.LocalRateLimitEngine;
import com.cat.common.ratelimit.engine.RateLimitEngine;
import com.cat.common.ratelimit.engine.RedisRateLimitEngine;
import com.cat.common.ratelimit.service.DefaultRateLimiterService;
import com.cat.common.ratelimit.service.RateLimiterService;
import com.cat.common.ratelimit.spi.RateLimitKeyResolver;
import com.cat.common.ratelimit.spi.RateLimitRuleProvider;
import com.cat.common.ratelimit.spi.RateLimitSubjectProvider;
import com.cat.common.ratelimit.support.DimensionKeyResolver;
import com.cat.common.ratelimit.support.MicrometerRateLimitMetricsRecorder;
import com.cat.common.ratelimit.support.NoopRateLimitSubjectProvider;
import com.cat.common.ratelimit.support.RateLimitMetricsRecorder;
import com.cat.common.ratelimit.support.RateLimitResponseHeaderRecorder;
import com.cat.common.ratelimit.support.SpelKeyEvaluator;
import com.cat.common.ratelimit.web.RateLimitHeaderWriter;
import com.cat.common.ratelimit.web.RateLimitInterceptor;
import com.cat.common.ratelimit.web.RateLimitWebMvcConfigurer;
import com.cat.common.ratelimit.web.SecurityWebRateLimitSubjectProvider;
import com.cat.common.ratelimit.web.WebRateLimitSubjectProvider;
import io.micrometer.core.instrument.MeterRegistry;
import org.aspectj.lang.ProceedingJoinPoint;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Collections;
import java.util.Map;

/**
 * 限流底座自动配置。
 * <p>
 * 支持按类路径自动按需装配：Redis Lua 分布式引擎、本地内存引擎、AOP 注解切面、
 * Spring MVC 路径拦截器、Security/Servlet 主体解析桥接与 Micrometer 指标上报；
 * 所有核心 Bean 均标注 {@link ConditionalOnMissingBean}，方便业务服务按需替换。
 */
@AutoConfiguration(after = RedisAutoConfiguration.class)
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public LocalRateLimitEngine localRateLimitEngine(RateLimitProperties properties) {
        return new LocalRateLimitEngine(properties.getMaxLocalKeys());
    }

    @Bean
    @ConditionalOnMissingBean
    public SpelKeyEvaluator spelKeyEvaluator() {
        return new SpelKeyEvaluator();
    }

    @Bean
    @ConditionalOnMissingBean
    public RateLimitRuleProvider rateLimitRuleProvider(RateLimitProperties properties) {
        return properties::getGlobalRules;
    }

    @Bean
    @ConditionalOnMissingBean
    public DimensionKeyResolver dimensionKeyResolver(ObjectProvider<RateLimitSubjectProvider> subjectProvider,
                                                     SpelKeyEvaluator spelKeyEvaluator,
                                                     ObjectProvider<Map<String, RateLimitKeyResolver>> resolversProvider) {
        RateLimitSubjectProvider subject = subjectProvider.getIfAvailable(NoopRateLimitSubjectProvider::new);
        Map<String, RateLimitKeyResolver> resolvers = resolversProvider.getIfAvailable(Collections::emptyMap);
        return new DimensionKeyResolver(subject, spelKeyEvaluator, resolvers);
    }

    @Bean
    @ConditionalOnMissingBean
    public RateLimiterService rateLimiterService(RateLimitProperties properties,
                                                 ObjectProvider<RedisRateLimitEngine> redisEngineProvider,
                                                 LocalRateLimitEngine localRateLimitEngine,
                                                 ObjectProvider<RateLimitSubjectProvider> subjectProvider,
                                                 ObjectProvider<RateLimitMetricsRecorder> metricsRecorderProvider) {
        return new DefaultRateLimiterService(
                properties,
                redisEngineProvider.getIfAvailable(),
                localRateLimitEngine,
                subjectProvider.getIfAvailable(NoopRateLimitSubjectProvider::new),
                metricsRecorderProvider.getIfAvailable(() -> RateLimitMetricsRecorder.NOOP)
        );
    }

    /**
     * Redis 分布式引擎配置（仅在类路径与容器均存在 StringRedisTemplate 时装配）
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(StringRedisTemplate.class)
    static class RedisEngineConfiguration {

        @Bean("redisRateLimitEngine")
        @ConditionalOnBean(StringRedisTemplate.class)
        @ConditionalOnMissingBean(RedisRateLimitEngine.class)
        public RedisRateLimitEngine redisRateLimitEngine(StringRedisTemplate stringRedisTemplate,
                                                         @Value("${spring.application.name:}") String applicationName) {
            return new RedisRateLimitEngine(stringRedisTemplate, applicationName);
        }
    }

    /**
     * Micrometer 指标配置（仅在类路径与容器存在 MeterRegistry 时装配）
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(MeterRegistry.class)
    static class MetricsConfiguration {

        @Bean
        @ConditionalOnBean(MeterRegistry.class)
        @ConditionalOnMissingBean(RateLimitMetricsRecorder.class)
        public RateLimitMetricsRecorder rateLimitMetricsRecorder(MeterRegistry meterRegistry) {
            return new MicrometerRateLimitMetricsRecorder(meterRegistry);
        }
    }

    /**
     * Web + Security 主体解析配置（优先级高于纯 Web 主体解析）
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(name = "com.cat.common.security.util.SecurityUtils")
    static class SecurityWebSubjectConfiguration {

        @Bean
        @ConditionalOnMissingBean(RateLimitSubjectProvider.class)
        public RateLimitSubjectProvider securityWebRateLimitSubjectProvider(RateLimitProperties properties) {
            return new SecurityWebRateLimitSubjectProvider(properties.isTrustProxyHeaders());
        }
    }

    /**
     * 纯 Servlet Web 集成配置（响应头回写、默认 IP 主体解析与全局/路径拦截器）
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(HandlerInterceptor.class)
    static class WebConfiguration {

        @Bean
        @ConditionalOnMissingClass("com.cat.common.security.util.SecurityUtils")
        @ConditionalOnMissingBean(RateLimitSubjectProvider.class)
        public RateLimitSubjectProvider webRateLimitSubjectProvider(RateLimitProperties properties) {
            return new WebRateLimitSubjectProvider(properties.isTrustProxyHeaders());
        }

        @Bean
        @ConditionalOnMissingBean(RateLimitHeaderWriter.class)
        public RateLimitHeaderWriter rateLimitHeaderWriter(RateLimitProperties properties) {
            return new RateLimitHeaderWriter(properties.isWriteHeaders());
        }

        @Bean
        @ConditionalOnMissingBean
        @ConditionalOnProperty(prefix = "cat.ratelimit", name = "enabled", havingValue = "true", matchIfMissing = true)
        public RateLimitInterceptor rateLimitInterceptor(RateLimitProperties properties,
                                                         RateLimitRuleProvider ruleProvider,
                                                         RateLimiterService rateLimiterService,
                                                         DimensionKeyResolver dimensionKeyResolver,
                                                         RateLimitHeaderWriter headerWriter) {
            return new RateLimitInterceptor(properties, ruleProvider, rateLimiterService, dimensionKeyResolver, headerWriter);
        }

        @Bean
        @ConditionalOnBean(RateLimitInterceptor.class)
        @ConditionalOnMissingBean
        public RateLimitWebMvcConfigurer rateLimitWebMvcConfigurer(RateLimitInterceptor rateLimitInterceptor) {
            return new RateLimitWebMvcConfigurer(rateLimitInterceptor);
        }
    }

    /**
     * AOP 注解切面配置（仅在引入 spring-boot-starter-aop 且限流启用时装配）
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(ProceedingJoinPoint.class)
    @ConditionalOnProperty(prefix = "cat.ratelimit", name = "enabled", havingValue = "true", matchIfMissing = true)
    static class AopConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public RateLimitAspect rateLimitAspect(RateLimitProperties properties,
                                               RateLimiterService rateLimiterService,
                                               DimensionKeyResolver dimensionKeyResolver,
                                               ObjectProvider<RateLimitResponseHeaderRecorder> headerRecorderProvider) {
            return new RateLimitAspect(
                    properties,
                    rateLimiterService,
                    dimensionKeyResolver,
                    headerRecorderProvider.getIfAvailable(() -> RateLimitResponseHeaderRecorder.NOOP)
            );
        }
    }

}
