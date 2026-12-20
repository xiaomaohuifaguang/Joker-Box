# log（HTTP 审计日志域）

通过 Spring AOP 切面自动采集 HTTP 接口调用记录，递归脱敏敏感参数并异步落库，提供审计日志只读查询。

## 涉及数据表与路由

- **数据表**：`cat_web_log`（归档表：`cat_web_log_bak`，Mapper XML：`mapper/log/WebLogMapper.xml`，表结构演进需两表同步维护）
- **路由前缀**：`/webLog`（仅只读 `GET /webLog/info`、`POST /webLog/queryPage`，Knife4j 分组：`05-审计日志`）
- **核心切面**：`aspect.WebLogAspect`

## 配置项（`cat.web-log`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `enabled` | `true` | 是否开启审计采集 |
| `max-length` | `2000` | 单字段（参数/返回值/异常信息）最大截断长度 |
| `exclude-paths` | `["/webLog/**", "/auth/avatar"]` | 排除采集的 Ant 路径列表 |

## 关键约束

- **非阻塞异步落库**：持久化任务投递至 `ThreadPoolConfig.WEB_LOG_EXECUTOR`（队列满时限频告警并淘汰最老任务，绝不阻塞主业务请求）。
- **敏感字段脱敏**：采集阶段基于 Jackson 递归脱敏 `password`、`token`、`secret`、`authorization`、`apiKey` 等字段，并对 `/auth/getToken` 响应体做脱敏处理。
- **链路追踪关联**：切面在主请求线程阶段捕获 SLF4J MDC 中的 `traceId`（对应响应头 `X-Trace-Id`）写入 `trace_id` 字段，分页查询支持按 `traceId` 精确检索。
- **定期归档**：由 `task` 域的 `WebLogBakTask` 每日定时调用 `WebLogMapper.archiveBefore` 将过期日志归档至 `cat_web_log_bak` 并清理主表。
