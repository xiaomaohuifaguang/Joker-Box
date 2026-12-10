package com.cat.simple.config;

import com.cat.common.security.model.LoginUser;
import com.cat.common.web.filter.TraceIdFilter;
import com.cat.simple.support.TestSecuritySupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.i18n.TimeZoneAwareLocaleContext;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;

import java.io.IOException;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 样板 ①（基础设施纯单元测试）：不启动 Spring 容器，毫秒级验证线程池上下文快照、拒绝策略与异常兜底。
 */
@DisplayName("ThreadPoolConfig 线程池配置单元测试")
class ThreadPoolConfigTest {

    private final ThreadPoolConfig config = new ThreadPoolConfig();
    private ThreadPoolTaskExecutor executor;

    @AfterEach
    void tearDown() {
        if (executor != null) {
            executor.shutdown();
            executor = null;
        }
        MDC.clear();
        TestSecuritySupport.clear();
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @DisplayName("异步任务应快照透传 MDC、Authentication 与惰性 LocaleContext，不受主线程回收/清空影响")
    void shouldPropagateSnapshotWithoutHoldingMutableReferences() throws Exception {
        // given
        executor = config.commonTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(10);
        executor.afterPropertiesSet();

        MDC.put(TraceIdFilter.MDC_KEY, "trace-snapshot-001");
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());

        // 模拟 DispatcherServlet 依赖 HttpServletRequest 的惰性 LocaleContext：请求回收后再读即抛异常
        AtomicBoolean requestRecycled = new AtomicBoolean(false);
        TimeZone shanghai = TimeZone.getTimeZone("Asia/Shanghai");
        LocaleContextHolder.setLocaleContext(new TimeZoneAwareLocaleContext() {
            @Override
            public Locale getLocale() {
                if (requestRecycled.get()) {
                    throw new IllegalStateException("HttpServletRequest 已回收");
                }
                return Locale.CHINA;
            }

            @Override
            public TimeZone getTimeZone() {
                if (requestRecycled.get()) {
                    throw new IllegalStateException("HttpServletRequest 已回收");
                }
                return shanghai;
            }
        });

        CountDownLatch allowRun = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> workerTraceId = new AtomicReference<>();
        AtomicReference<Integer> workerUserId = new AtomicReference<>();
        AtomicReference<Locale> workerLocale = new AtomicReference<>();
        AtomicReference<TimeZone> workerTimeZone = new AtomicReference<>();
        AtomicReference<Throwable> workerError = new AtomicReference<>();

        // when: 提交任务后立刻清空主线程上下文并标记 request 已回收，再放行子线程执行
        executor.execute(() -> {
            try {
                assertThat(allowRun.await(3, TimeUnit.SECONDS)).isTrue();
                workerTraceId.set(MDC.get(TraceIdFilter.MDC_KEY));
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.getPrincipal() instanceof LoginUser user) {
                    workerUserId.set(user.getUserId());
                }
                workerLocale.set(LocaleContextHolder.getLocale());
                workerTimeZone.set(LocaleContextHolder.getTimeZone());
            } catch (Throwable t) {
                workerError.set(t);
            } finally {
                done.countDown();
            }
        });

        SecurityContext callerSecurity = SecurityContextHolder.getContext();
        callerSecurity.setAuthentication(null); // 模拟登出清空原 SecurityContext 对象
        MDC.clear();
        requestRecycled.set(true);
        LocaleContextHolder.resetLocaleContext();
        allowRun.countDown();

        // then
        assertThat(done.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(workerError.get()).isNull();
        assertThat(workerTraceId.get()).isEqualTo("trace-snapshot-001");
        assertThat(workerUserId.get()).isEqualTo(1001);
        assertThat(workerLocale.get()).isEqualTo(Locale.CHINA);
        assertThat(workerTimeZone.get()).isEqualTo(shanghai);
    }

    @Test
    @DisplayName("CallerRunsPolicy 回退到调用线程执行后，必须完整恢复调用线程原有上下文")
    void shouldRestoreCallerContextWhenCallerRunsPolicyFallsBack() throws Exception {
        // given: 单线程 + 0 队列，第 2 个任务必定回退到当前调用线程执行
        executor = config.commonTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(0);
        executor.afterPropertiesSet();

        CountDownLatch workerBusy = new CountDownLatch(1);
        CountDownLatch releaseWorker = new CountDownLatch(1);
        executor.execute(() -> {
            workerBusy.countDown();
            try {
                releaseWorker.await(3, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
        assertThat(workerBusy.await(3, TimeUnit.SECONDS)).isTrue();

        MDC.put(TraceIdFilter.MDC_KEY, "caller-trace");
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.defaultUser());
        LocaleContextHolder.setLocale(Locale.US);

        Thread callerThread = Thread.currentThread();
        AtomicReference<Thread> executedOn = new AtomicReference<>();

        // when: 任务内部故意篡改 MDC / SecurityContext / LocaleContext
        try {
            executor.execute(() -> {
                executedOn.set(Thread.currentThread());
                MDC.put(TraceIdFilter.MDC_KEY, "mutated-trace");
                SecurityContextHolder.clearContext();
                LocaleContextHolder.setLocale(Locale.JAPAN);
            });
        } finally {
            releaseWorker.countDown();
        }

        // then: 确实回退到了调用线程，且原有上下文完全恢复
        assertThat(executedOn.get()).isSameAs(callerThread);
        assertThat(MDC.get(TraceIdFilter.MDC_KEY)).isEqualTo("caller-trace");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(((LoginUser) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getUserId())
                .isEqualTo(1001);
        assertThat(LocaleContextHolder.getLocale()).isEqualTo(Locale.US);
    }

    @Test
    @DisplayName("审计日志池队列满时应淘汰最老排队任务、保留新任务且不抛异常")
    void shouldDropOldestQueuedTaskWhenWebLogPoolIsFull() throws Exception {
        // given: 1 工作线程 + 1 队列容量
        executor = config.webLogTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(1);
        executor.afterPropertiesSet();

        CountDownLatch workerBusy = new CountDownLatch(1);
        CountDownLatch releaseWorker = new CountDownLatch(1);
        AtomicBoolean oldestExecuted = new AtomicBoolean(false);
        CountDownLatch newestDone = new CountDownLatch(1);

        // 任务 0 占满工作线程
        executor.execute(() -> {
            workerBusy.countDown();
            try {
                releaseWorker.await(3, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
        assertThat(workerBusy.await(3, TimeUnit.SECONDS)).isTrue();

        // when: 任务 1 进入队列，任务 2 触发淘汰任务 1 并入队
        executor.execute(() -> oldestExecuted.set(true));
        executor.execute(newestDone::countDown);
        releaseWorker.countDown();

        // then
        assertThat(newestDone.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(oldestExecuted.get()).isFalse();
    }

    @Test
    @DisplayName("裸 execute() 抛出运行时异常或 @SneakyThrows 受检异常时应兜底捕获，不影响后续任务")
    void shouldSwallowUncaughtExceptionsOnBareExecute() throws Exception {
        // given
        executor = config.commonTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(10);
        executor.afterPropertiesSet();

        CountDownLatch followUpDone = new CountDownLatch(1);

        // when
        executor.execute(() -> {
            throw new IllegalStateException("模拟未捕获运行时异常");
        });
        executor.execute(() -> sneakyThrow(new IOException("模拟 @SneakyThrows 受检异常")));
        executor.execute(followUpDone::countDown);

        // then
        assertThat(followUpDone.await(3, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("AsyncSupportConfig 与 mvcAsyncSupportConfigurer 应分别将 commonTaskExecutor 绑定到 @Async 与 Spring MVC 异步支持")
    void asyncSupportConfigShouldBindCommonExecutorToAsyncAndMvc() throws Exception {
        executor = config.commonTaskExecutor();
        ThreadPoolConfig.AsyncSupportConfig support = new ThreadPoolConfig.AsyncSupportConfig(executor);

        assertThat(support.getAsyncExecutor()).isSameAs(executor);
        assertThat(support.getAsyncUncaughtExceptionHandler()).isNotNull();

        AsyncSupportConfigurer mvcConfigurer = new AsyncSupportConfigurer();
        config.mvcAsyncSupportConfigurer(executor).configureAsyncSupport(mvcConfigurer);
        java.lang.reflect.Field field = AsyncSupportConfigurer.class.getDeclaredField("taskExecutor");
        field.setAccessible(true);
        assertThat(field.get(mvcConfigurer)).isSameAs(executor);
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> void sneakyThrow(Throwable t) throws E {
        throw (E) t;
    }

}
