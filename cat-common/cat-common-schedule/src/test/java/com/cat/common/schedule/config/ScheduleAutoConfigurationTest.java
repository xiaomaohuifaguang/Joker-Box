package com.cat.common.schedule.config;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.redis.spring.RedisLockProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("ScheduleAutoConfiguration 自动装配与定时调度单元测试")
class ScheduleAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ScheduleAutoConfiguration.class));

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    @DisplayName("cat.schedule.enabled=false 时应完全退避，不注册 TaskScheduler 与 LockProvider")
    void shouldBackOffWhenDisabled() {
        contextRunner
                .withPropertyValues("cat.schedule.enabled=false")
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
                .run(context -> {
                    assertThat(context).doesNotHaveBean(TaskScheduler.class);
                    assertThat(context).doesNotHaveBean(LockProvider.class);
                });
    }

    @Test
    @DisplayName("启用且存在 RedisConnectionFactory 时应自动装配多线程 TaskScheduler 与 RedisLockProvider")
    void shouldAutoConfigureSchedulerAndRedisLockProvider() {
        contextRunner
                .withPropertyValues(
                        "spring.application.name=joker-box",
                        "cat.schedule.pool-size=3",
                        "cat.schedule.thread-name-prefix=custom-sched-"
                )
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
                .run(context -> {
                    assertThat(context).hasSingleBean(ThreadPoolTaskScheduler.class);
                    assertThat(context).hasSingleBean(LockProvider.class);
                    assertThat(context.getBean(LockProvider.class)).isInstanceOf(RedisLockProvider.class);

                    ThreadPoolTaskScheduler scheduler = context.getBean(ThreadPoolTaskScheduler.class);
                    assertThat(scheduler.getThreadNamePrefix()).isEqualTo("custom-sched-");

                    CountDownLatch latch = new CountDownLatch(1);
                    AtomicReference<String> observedTraceId = new AtomicReference<>();
                    scheduler.execute(() -> {
                        observedTraceId.set(MDC.get(ScheduleAutoConfiguration.MDC_TRACE_ID_KEY));
                        latch.countDown();
                    });
                    assertThat(latch.await(3, TimeUnit.SECONDS)).isTrue();
                    assertThat(observedTraceId.get()).isNotBlank().hasSize(32);
                });
    }

    @Test
    @DisplayName("无 RedisConnectionFactory 或业务自定义 LockProvider 时应尊重条件与覆写")
    void shouldRespectMissingRedisAndCustomLockProvider() {
        // 无 RedisConnectionFactory 时不报错，仅装配 TaskScheduler
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(TaskScheduler.class);
            assertThat(context).doesNotHaveBean(LockProvider.class);
        });

        // 业务自定义 LockProvider 时不覆盖
        LockProvider customProvider = mock(LockProvider.class);
        contextRunner
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
                .withBean("customLockProvider", LockProvider.class, () -> customProvider)
                .run(context -> {
                    assertThat(context).hasSingleBean(LockProvider.class);
                    assertThat(context.getBean(LockProvider.class)).isSameAs(customProvider);
                });
    }

    @Test
    @DisplayName("wrapWithTraceId 与环境前缀解析工具方法应正确处理边界与还原原 MDC")
    void traceIdWrapperAndPropertyHelpersShouldWork() {
        MDC.put(ScheduleAutoConfiguration.MDC_TRACE_ID_KEY, "outer-trace");
        AtomicReference<String> innerTrace = new AtomicReference<>();
        ScheduleAutoConfiguration.wrapWithTraceId(() ->
                innerTrace.set(MDC.get(ScheduleAutoConfiguration.MDC_TRACE_ID_KEY))
        ).run();
        assertThat(innerTrace.get()).isNotBlank().isNotEqualTo("outer-trace");
        assertThat(MDC.get(ScheduleAutoConfiguration.MDC_TRACE_ID_KEY)).isEqualTo("outer-trace");

        MDC.clear();
        ScheduleAutoConfiguration.wrapWithTraceId(() ->
                innerTrace.set(MDC.get(ScheduleAutoConfiguration.MDC_TRACE_ID_KEY))
        ).run();
        assertThat(innerTrace.get()).isNotBlank();
        assertThat(MDC.get(ScheduleAutoConfiguration.MDC_TRACE_ID_KEY)).isNull();

        ScheduleProperties props = new ScheduleProperties();
        assertThat(ScheduleAutoConfiguration.resolveLockEnvironment(props, "joker-box"))
                .isEqualTo("joker-box:shedLock");
        assertThat(ScheduleAutoConfiguration.resolveLockEnvironment(props, " "))
                .isEqualTo("cat-app:shedLock");
        props.setLockEnvironment("prod-env");
        assertThat(ScheduleAutoConfiguration.resolveLockEnvironment(props, "joker-box"))
                .isEqualTo("prod-env");

        assertThat(ScheduleAutoConfiguration.resolveKeyPrefix(props)).isEqualTo("job-lock");
        props.setKeyPrefix("  ");
        assertThat(ScheduleAutoConfiguration.resolveKeyPrefix(props)).isEqualTo("job-lock");
        props.setKeyPrefix("custom-lock");
        assertThat(ScheduleAutoConfiguration.resolveKeyPrefix(props)).isEqualTo("custom-lock");
    }

}
