package com.cat.common.schedule.config;

import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.redis.spring.RedisLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.util.StringUtils;

import java.util.UUID;

/**
 * 定时任务调度与 ShedLock 分布式锁自动配置。
 * <p>
 * <ul>
 *   <li>受总开关 {@code cat.schedule.enabled}（默认 {@code true}）控制，离线测试环境设为 {@code false} 即可整体关闭；</li>
 *   <li>自动装配多线程 {@link TaskScheduler}（含统一未捕获异常日志、优雅停机等待与独立 {@code traceId} MDC 注入）；</li>
 *   <li>当容器存在 {@link RedisConnectionFactory} 时自动装配基于 Redis 的 ShedLock {@link LockProvider}，
 *       默认隔离段为 {@code ${spring.application.name}:shedLock}，支持业务侧通过自定义 {@link LockProvider} Bean 覆写。</li>
 * </ul>
 */
@Slf4j
@AutoConfiguration(after = RedisAutoConfiguration.class)
@ConditionalOnClass({EnableScheduling.class, LockProvider.class})
@EnableConfigurationProperties(ScheduleProperties.class)
@ConditionalOnProperty(prefix = "cat.schedule", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableScheduling
@EnableSchedulerLock(
        defaultLockAtMostFor = "${cat.schedule.default-lock-at-most-for:30m}",
        defaultLockAtLeastFor = "${cat.schedule.default-lock-at-least-for:0s}"
)
public class ScheduleAutoConfiguration {

    public static final String MDC_TRACE_ID_KEY = "traceId";

    @Bean
    @ConditionalOnMissingBean(TaskScheduler.class)
    public ThreadPoolTaskScheduler catTaskScheduler(ScheduleProperties properties) {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(Math.max(1, properties.getPoolSize()));
        scheduler.setThreadNamePrefix(
                StringUtils.hasText(properties.getThreadNamePrefix())
                        ? properties.getThreadNamePrefix()
                        : "cat-schedule-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(Math.max(0, properties.getAwaitTerminationSeconds()));
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.setErrorHandler(ex -> log.error("[Schedule] 定时任务执行未捕获异常", ex));
        if (properties.isTraceIdEnabled()) {
            scheduler.setTaskDecorator(ScheduleAutoConfiguration::wrapWithTraceId);
        }
        return scheduler;
    }

    static Runnable wrapWithTraceId(Runnable delegate) {
        return () -> {
            String previousTraceId = MDC.get(MDC_TRACE_ID_KEY);
            String taskTraceId = UUID.randomUUID().toString().replace("-", "");
            MDC.put(MDC_TRACE_ID_KEY, taskTraceId);
            try {
                delegate.run();
            } finally {
                if (previousTraceId != null) {
                    MDC.put(MDC_TRACE_ID_KEY, previousTraceId);
                } else {
                    MDC.remove(MDC_TRACE_ID_KEY);
                }
            }
        };
    }

    static String resolveLockEnvironment(ScheduleProperties properties, String applicationName) {
        if (StringUtils.hasText(properties.getLockEnvironment())) {
            return properties.getLockEnvironment().trim();
        }
        String app = StringUtils.hasText(applicationName) ? applicationName.trim() : "cat-app";
        return app + ":shedLock";
    }

    static String resolveKeyPrefix(ScheduleProperties properties) {
        return StringUtils.hasText(properties.getKeyPrefix())
                ? properties.getKeyPrefix().trim()
                : "job-lock";
    }

    /**
     * Redis 分布式锁提供者自动装配（仅当类路径与容器中存在 {@link RedisConnectionFactory} 且业务未自定义 {@link LockProvider} 时生效）
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({RedisConnectionFactory.class, RedisLockProvider.class})
    static class RedisLockProviderConfiguration {

        @Bean
        @ConditionalOnBean(RedisConnectionFactory.class)
        @ConditionalOnMissingBean(LockProvider.class)
        public LockProvider shedLockProvider(RedisConnectionFactory connectionFactory,
                                             ScheduleProperties properties,
                                             @Value("${spring.application.name:cat-app}") String applicationName) {
            String keyPrefix = resolveKeyPrefix(properties);
            String environment = resolveLockEnvironment(properties, applicationName);
            log.info("[Schedule] 装配 ShedLock RedisLockProvider (keyPrefix={}, environment={})", keyPrefix, environment);
            return new RedisLockProvider(connectionFactory, keyPrefix, environment);
        }

    }

}
