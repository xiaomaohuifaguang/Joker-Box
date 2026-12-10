# cat-common-schedule

基于 Spring Scheduling + ShedLock 的定时任务调度与分布式锁公共 Starter。

## 核心能力

- **一键开关（`cat.schedule.enabled`）**：默认 `true`；在离线测试或无需跑定时任务的节点设为 `false` 即可关闭 `@EnableScheduling`、`@EnableSchedulerLock`、`TaskScheduler` 与 `LockProvider`。
- **多线程调度池**：自动装配 `ThreadPoolTaskScheduler`（默认 `pool-size=4`），避免 Spring 默认单线程导致慢任务阻塞其他定时任务，支持优雅停机等待与统一未捕获异常日志。
- **链路追踪注入**：每次定时任务触发自动生成独立 `traceId` 写入 SLF4J MDC，执行结束后自动清理/恢复。
- **分布式锁自动装配**：当容器存在 `RedisConnectionFactory` 时，自动装配 ShedLock `RedisLockProvider`，默认隔离段为 `${spring.application.name}:shedLock`（与历史键空间完全兼容），并支持通过自定义 `LockProvider` Bean 覆写（如切换 JDBC 锁）。

## 配置项（`cat.schedule`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `enabled` | `true` | 是否启用定时任务调度与 ShedLock 自动装配 |
| `pool-size` | `4` | 调度线程池核心大小 |
| `thread-name-prefix` | `cat-schedule-` | 调度线程名前缀 |
| `await-termination-seconds` | `30` | 停机等待正在执行任务完成的最大秒数 |
| `default-lock-at-most-for` | `30m` | ShedLock 全局默认最大锁持有时间 |
| `default-lock-at-least-for` | `0s` | ShedLock 全局默认最小锁持有时间 |
| `key-prefix` | `job-lock` | ShedLock Redis Key 前缀 |
| `lock-environment` | `${spring.application.name}:shedLock` | ShedLock 应用/环境隔离段 |
| `trace-id-enabled` | `true` | 是否为每次定时任务触发自动注入 MDC `traceId` |
