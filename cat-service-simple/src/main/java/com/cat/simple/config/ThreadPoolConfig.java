package com.cat.simple.config;

import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.i18n.SimpleTimeZoneAwareLocaleContext;
import org.springframework.context.i18n.TimeZoneAwareLocaleContext;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.core.task.TaskDecorator;
import org.springframework.lang.NonNull;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 服务级线程池统一配置：
 * <ul>
 *   <li>通过 {@link AsyncSupportConfig} 同时实现 {@link AsyncConfigurer} 与 {@link WebMvcConfigurer#configureAsyncSupport}，显式指定裸 {@code @Async} 与 MVC 异步请求（{@code SseEmitter}/{@code Callable}/{@code StreamingResponseBody}）默认线程池及未捕获异常处理器，避免多 Executor 场景下退化为无界 {@code SimpleAsyncTaskExecutor}</li>
 *   <li>按业务域舱壁隔离（各自独立的容量、拒绝策略与线程名前缀）</li>
 *   <li>统一挂载 {@link ContextCopyingTaskDecorator} 快照透传 MDC（traceId）、Authentication 与 LocaleContext</li>
 *   <li>停机预算：Spring 6.1+ 下 {@code waitForTasksToCompleteOnShutdown=true} 的 {@code awaitTermination} 在 Web 优雅停机之后的 {@code destroy()} 阶段串行执行，最坏停机总时长 ≈ Web 优雅停机 + (10+10+5=25s)，部署侧（如 K8s {@code terminationGracePeriodSeconds}）需按全链路预算配置</li>
 *   <li>约束说明：自定义 Executor 后 {@code spring.task.execution.*} 不再生效；使用 {@code CallerRunsPolicy} 的池回退到调用线程时会沿用调用方事务上下文（异常可能触发 {@code UnexpectedRollbackException}），独立事务应显式标注 {@code Propagation.REQUIRES_NEW}，且外部 IO（如 SMTP）必须配置超时</li>
 * </ul>
 */
@Slf4j
@EnableAsync
@Configuration(proxyBeanMethods = false)
public class ThreadPoolConfig {

    /**
     * 通用异步线程池（作为裸 @Async 默认执行器）
     */
    public static final String COMMON_EXECUTOR = "commonTaskExecutor";

    /**
     * 邮件异步发送线程池
     */
    public static final String MAIL_EXECUTOR = "mailTaskExecutor";

    /**
     * 审计日志异步落库线程池（仅限无返回值 fire-and-forget 任务，禁止用于需要 get/join 的 Future，队列满时限频告警并淘汰最老任务）
     */
    public static final String WEB_LOG_EXECUTOR = "webLogTaskExecutor";

    /**
     * SSE 流式连接心跳保活调度器（轻量级守护线程，仅用于定时刷出心跳帧，不实现 TaskScheduler 以免干扰 cat-common-schedule）
     */
    public static final String SSE_HEARTBEAT_SCHEDULER = "sseHeartbeatScheduler";

    /**
     * AI 流式消费与后台生成专用线程池（与通用池舱壁隔离，避免阻塞式 Redis Stream XREAD 占满 commonTaskExecutor）
     */
    public static final String AI_STREAM_EXECUTOR = "aiStreamTaskExecutor";

    private static final TaskDecorator CONTEXT_COPYING_DECORATOR = new ContextCopyingTaskDecorator();

    /**
     * 通用异步线程池（同时注册 Spring Boot 默认别名 {@code applicationTaskExecutor}，供 Flowable 等生态组件按名注入）
     */
    @Bean(name = {COMMON_EXECUTOR, TaskExecutionAutoConfiguration.APPLICATION_TASK_EXECUTOR_BEAN_NAME})
    public ThreadPoolTaskExecutor commonTaskExecutor() {
        return buildExecutor(8, 8, 200, "async-", new LoggingCallerRunsPolicy(COMMON_EXECUTOR), 10);
    }

    @Bean(name = MAIL_EXECUTOR)
    public ThreadPoolTaskExecutor mailTaskExecutor() {
        return buildExecutor(4, 4, 100, "mail-send-", new LoggingCallerRunsPolicy(MAIL_EXECUTOR), 10);
    }

    @Bean(name = WEB_LOG_EXECUTOR)
    public ThreadPoolTaskExecutor webLogTaskExecutor() {
        return buildExecutor(2, 2, 500, "web-log-", new LoggingDiscardOldestPolicy(WEB_LOG_EXECUTOR), 5);
    }

    @Bean(name = AI_STREAM_EXECUTOR)
    public ThreadPoolTaskExecutor aiStreamTaskExecutor() {
        return buildExecutor(32, 32, 64, "ai-stream-", new LoggingCallerRunsPolicy(AI_STREAM_EXECUTOR), 5);
    }

    /**
     * SSE 流式连接心跳调度器：开启 removeOnCancelPolicy 避免取消任务堆积，使用守护线程并在停机时立即 shutdownNow 释放。
     */
    @Bean(name = SSE_HEARTBEAT_SCHEDULER, destroyMethod = "shutdownNow")
    public ScheduledExecutorService sseHeartbeatScheduler() {
        AtomicInteger seq = new AtomicInteger(1);
        ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(2, runnable -> {
            Thread thread = new Thread(runnable, "sse-heartbeat-" + seq.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        });
        scheduler.setRemoveOnCancelPolicy(true);
        return scheduler;
    }

    /**
     * 接管 Spring MVC 异步请求（{@code SseEmitter}/{@code Callable}/{@code StreamingResponseBody}）执行器，
     * 避免多 Executor 场景下退化为无界 {@code SimpleAsyncTaskExecutor}；作为 {@code @Bean} 注册在 {@code ThreadPoolConfig}
     * 内部而非由类本身实现 {@code WebMvcConfigurer}，以保持 {@code @WebMvcTest} 切片隔离。
     */
    @Bean
    public WebMvcConfigurer mvcAsyncSupportConfigurer(@Qualifier(COMMON_EXECUTOR) AsyncTaskExecutor commonTaskExecutor) {
        return new WebMvcConfigurer() {
            @Override
            public void configureAsyncSupport(@NonNull AsyncSupportConfigurer configurer) {
                configurer.setTaskExecutor(commonTaskExecutor);
            }
        };
    }

    /**
     * 统一构建 IO 友好型线程池：core == max 避免必须塞满队列才扩容，同时开启 allowCoreThreadTimeOut 让空闲线程 60s 后回收。
     */
    private ThreadPoolTaskExecutor buildExecutor(int corePoolSize,
                                                 int maxPoolSize,
                                                 int queueCapacity,
                                                 String threadNamePrefix,
                                                 RejectedExecutionHandler rejectedHandler,
                                                 int awaitTerminationSeconds) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setKeepAliveSeconds(60);
        executor.setAllowCoreThreadTimeOut(true);
        executor.setThreadNamePrefix(threadNamePrefix);
        executor.setTaskDecorator(CONTEXT_COPYING_DECORATOR);
        executor.setRejectedExecutionHandler(rejectedHandler);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(awaitTerminationSeconds);
        // 不手动调用 initialize()，交由 Spring InitializingBean.afterPropertiesSet() 初始化一次
        return executor;
    }

    /**
     * 独立注入默认异步执行器，避免 {@link AsyncConfigurer#getAsyncExecutor()} 依赖 {@code @Configuration} CGLIB 代理。
     */
    @Configuration(proxyBeanMethods = false)
    static class AsyncSupportConfig implements AsyncConfigurer {

        private final Executor commonTaskExecutor;

        AsyncSupportConfig(@Qualifier(COMMON_EXECUTOR) Executor commonTaskExecutor) {
            this.commonTaskExecutor = commonTaskExecutor;
        }

        @Override
        public Executor getAsyncExecutor() {
            return commonTaskExecutor;
        }

        @Override
        public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
            return (ex, method, params) -> log.error(
                    "异步方法执行异常 [method={}.{}]",
                    method.getDeclaringClass().getSimpleName(),
                    method.getName(),
                    ex
            );
        }
    }

    /**
     * 带限频告警与计数的 CallerRunsPolicy：既能感知队列打满回退，也避免停机期间丢弃任务悄无声息。
     */
    private static final class LoggingCallerRunsPolicy implements RejectedExecutionHandler {

        private static final long WARN_INTERVAL_MILLIS = 10_000L;

        private final String poolName;
        private final AtomicLong callerRunsCount = new AtomicLong(0);
        private final AtomicLong shutdownDroppedCount = new AtomicLong(0);
        private final AtomicLong lastWarnMillis = new AtomicLong(0);

        private LoggingCallerRunsPolicy(String poolName) {
            this.poolName = poolName;
        }

        @Override
        public void rejectedExecution(Runnable r, ThreadPoolExecutor e) {
            if (e.isShutdown()) {
                long dropped = shutdownDroppedCount.incrementAndGet();
                if (shouldWarn()) {
                    log.warn("线程池 [{}] 已处于关闭状态，丢弃新提交任务 [累计丢弃={}]", poolName, dropped);
                }
                return;
            }
            long fallbackCount = callerRunsCount.incrementAndGet();
            if (shouldWarn()) {
                log.warn("线程池 [{}] 队列已满，任务回退至调用线程执行 [累计回退={}, queueSize={}, active={}]",
                        poolName, fallbackCount, e.getQueue().size(), e.getActiveCount());
            }
            r.run();
        }

        private boolean shouldWarn() {
            long now = System.currentTimeMillis();
            long prev = lastWarnMillis.get();
            return now - prev >= WARN_INTERVAL_MILLIS && lastWarnMillis.compareAndSet(prev, now);
        }
    }

    /**
     * 带限频告警与计数的淘汰最老策略：直接 poll + offer 避免调用 {@code e.execute(r)} 触发 {@link TaskDecorator} 二次装饰与重复计数。
     */
    private static final class LoggingDiscardOldestPolicy implements RejectedExecutionHandler {

        private static final long WARN_INTERVAL_MILLIS = 10_000L;

        private final String poolName;
        private final AtomicLong droppedCount = new AtomicLong(0);
        private final AtomicLong lastWarnMillis = new AtomicLong(0);

        private LoggingDiscardOldestPolicy(String poolName) {
            this.poolName = poolName;
        }

        @Override
        public void rejectedExecution(Runnable r, ThreadPoolExecutor e) {
            if (e.isShutdown()) {
                recordDrop(e, true);
                return;
            }
            Runnable oldest = e.getQueue().poll();
            if (oldest != null) {
                recordDrop(e, false);
            }
            if (!e.getQueue().offer(r)) {
                // 极端并发下刚腾出的槽位被抢占，放弃当前任务
                recordDrop(e, false);
            }
        }

        private void recordDrop(ThreadPoolExecutor e, boolean shutdown) {
            long totalDropped = droppedCount.incrementAndGet();
            long now = System.currentTimeMillis();
            long prev = lastWarnMillis.get();
            if (now - prev >= WARN_INTERVAL_MILLIS && lastWarnMillis.compareAndSet(prev, now)) {
                if (shutdown) {
                    log.warn("线程池 [{}] 已处于关闭状态，丢弃新提交任务 [累计丢弃={}]", poolName, totalDropped);
                } else {
                    log.warn("线程池 [{}] 队列已满，触发淘汰任务 [累计丢弃={}, queueSize={}, active={}]",
                            poolName, totalDropped, e.getQueue().size(), e.getActiveCount());
                }
            }
        }
    }

    /**
     * 统一异步上下文装饰器：
     * <ul>
     *   <li>在提交线程上立即快照 SLF4J MDC（traceId 等）、Authentication 与 LocaleContext，不持有可变对象或已回收的 HttpServletRequest 引用</li>
     *   <li>捕获裸 {@code execute()} 逃逸的异常（含 {@code @SneakyThrows} 受检异常）并记录带 traceId 的错误日志（不干扰 Future / @Async 异常传播）</li>
     *   <li>在 {@code finally} 中恢复线程原有上下文，兼容 {@code CallerRunsPolicy} 回退到调用线程执行的场景</li>
     * </ul>
     */
    private static final class ContextCopyingTaskDecorator implements TaskDecorator {

        @Override
        @NonNull
        public Runnable decorate(@NonNull Runnable runnable) {
            Map<String, String> callerMdc = MDC.getCopyOfContextMap();
            Authentication callerAuth = SecurityContextHolder.getContext().getAuthentication();
            LocaleContext callerLocale = snapshotLocaleContext(LocaleContextHolder.getLocaleContext());
            return () -> {
                Map<String, String> previousMdc = MDC.getCopyOfContextMap();
                SecurityContext previousSecurity = SecurityContextHolder.getContext();
                LocaleContext previousLocale = LocaleContextHolder.getLocaleContext();
                try {
                    if (callerMdc != null) {
                        MDC.setContextMap(callerMdc);
                    } else {
                        MDC.clear();
                    }
                    if (callerAuth != null) {
                        SecurityContext copy = SecurityContextHolder.createEmptyContext();
                        copy.setAuthentication(callerAuth);
                        SecurityContextHolder.setContext(copy);
                    } else {
                        SecurityContextHolder.clearContext();
                    }
                    LocaleContextHolder.setLocaleContext(callerLocale);
                    runnable.run();
                } catch (Error err) {
                    log.error("异步任务发生严重错误", err);
                    throw err;
                } catch (Throwable ex) {
                    log.error("异步任务未捕获异常", ex);
                } finally {
                    if (previousMdc != null) {
                        MDC.setContextMap(previousMdc);
                    } else {
                        MDC.clear();
                    }
                    if (previousSecurity.getAuthentication() != null) {
                        SecurityContextHolder.setContext(previousSecurity);
                    } else {
                        SecurityContextHolder.clearContext();
                    }
                    LocaleContextHolder.setLocaleContext(previousLocale);
                }
            };
        }

        /**
         * 立即求值 Locale 与 TimeZone，避免异步线程访问已被容器回收的 HttpServletRequest。
         */
        private static LocaleContext snapshotLocaleContext(LocaleContext ctx) {
            if (ctx == null) {
                return null;
            }
            TimeZone timeZone = (ctx instanceof TimeZoneAwareLocaleContext tzCtx) ? tzCtx.getTimeZone() : null;
            return new SimpleTimeZoneAwareLocaleContext(ctx.getLocale(), timeZone);
        }
    }

}
