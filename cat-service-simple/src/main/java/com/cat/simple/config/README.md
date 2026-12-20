# config（服务级共享配置）

存放 `cat-service-simple` 全局共享的基础设施配置类。

## 类清单

| 类 | 职责与关键设计 |
|---|---|
| `MybatisConfig` | 独立承载 `@MapperScan("com.cat.simple.**.mapper")`，与启动类解耦以支持 `@WebMvcTest` 切片隔离 |
| `SecurityBeanConfig` | 注册 `PasswordEncoder`：当前沿用既有固定盐 SHA-256 算法以保持历史数据兼容，通过接口隔离便于后续平滑升级 |
| `ThreadPoolConfig` | 统一管理全服务异步线程池，并通过静态内部 `AsyncSupportConfig` 同时实现 `AsyncConfigurer` 与 `WebMvcConfigurer#configureAsyncSupport` 接管裸 `@Async` 及 MVC 异步请求（如 `SseEmitter`） |

## 线程池参数清单（`ThreadPoolConfig`）

| Bean / 常量 | `core / max / queue` | 拒绝策略 | 停机等待 | 用途与约束 |
|---|---|---|---|---|
| `commonTaskExecutor`（`COMMON_EXECUTOR`，别名 `applicationTaskExecutor`） | `8 / 8 / 200` | `LoggingCallerRunsPolicy` | `10s` | 裸 `@Async` 默认池、MVC 异步请求池（`SseEmitter`）、Flowable 等依赖 `applicationTaskExecutor` 的生态组件及通用异步任务 |
| `mailTaskExecutor` (`MAIL_EXECUTOR`) | `4 / 4 / 100` | `LoggingCallerRunsPolicy` | `10s` | 邮件异步发送（`application-dev.yaml` 已配 SMTP 5s/10s/10s 超时） |
| `webLogTaskExecutor` (`WEB_LOG_EXECUTOR`) | `2 / 2 / 500` | `LoggingDiscardOldestPolicy` | `5s` | 审计日志落库（**仅限 fire-and-forget**，禁止用于 `Future`） |
| `aiStreamTaskExecutor` (`AI_STREAM_EXECUTOR`) | `32 / 32 / 64` | `LoggingCallerRunsPolicy` | `5s` | AI 流式 SSE Redis Stream 消费者专用池（与 `commonTaskExecutor` 舱壁隔离，防止阻塞 `XREAD` 占满通用池） |
| `sseHeartbeatScheduler` (`SSE_HEARTBEAT_SCHEDULER`) | 调度线程 `2`（守护线程，`removeOnCancelPolicy=true`） | — | `shutdownNow` | SSE 定时心跳、集群租约续期与微批刷盘调度（不实现 `TaskScheduler`，不干扰 `cat-common-schedule`） |

> 所有池均开启 `allowCoreThreadTimeOut(true)`（空闲 60s 回收）并挂载 `ContextCopyingTaskDecorator`（快照 MDC、`Authentication`、`LocaleContext`）。停机最坏总耗时 ≈ `Web 优雅停机 + 25s`。
