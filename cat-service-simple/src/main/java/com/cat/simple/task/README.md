# task（定时任务与启动初始化域）

基于 `cat-common-schedule`（Spring Scheduling + ShedLock 分布式锁）承载服务级后台定时任务与启动幂等初始化器。

## 任务清单

| 类 | 触发方式 | 分布式锁名 | 职责说明 |
|---|---|---|---|
| `WebLogBakTask` | `@Scheduled`（默认每晚 `23:00`） | `WebLogBakTask.bak`（30m） | 事务内将超过保留天数的 `cat_web_log` 归档至 `cat_web_log_bak` 并清理主表 |
| `InitSystemTask` | `ApplicationRunner`（启动就绪后执行） | `InitSystemTask.initAuth`（2m） | 幂等校验并补齐超级管理员（id=1）、超级管理员角色（id=1）、普通用户角色（id=2）及关联绑定 |

## 配置项（`cat.schedule` / `cat.task`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `cat.schedule.enabled` | `true` | 全局定时调度与 ShedLock 开关（`application-test.yaml` 中为 `false`） |
| `cat.schedule.pool-size` | `4` | 定时任务调度线程池大小 |
| `cat.task.init-system-enabled` | `true` | 启动基础权限初始化开关（`application-test.yaml` 中为 `false`） |
| `cat.task.web-log-bak-cron` | `0 0 23 * * ?` | 审计日志每日归档 Cron |
| `cat.task.web-log-retain-days` | `1` | 审计日志主表保留天数 |
