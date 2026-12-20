# cat-common-opensearch

基于官方 `opensearch-java`（Apache HttpClient 5 Transport）的 OpenSearch 检索与向量索引 Starter，支持多节点配置、连接池超时与停机优雅关闭、统一时间序列化对齐、高频 CRUD/分页封装及启动索引初始化 SPI。

## 核心组件

| 类 | 说明 |
|---|---|
| `OpenSearchService` | 高频操作统一接口（自动拼接索引前缀、写入/更新/删除/获取、对接 `PageQuery`/`PageResult` 分页与 `CursorQuery`/`CursorResult` 原生 `search_after` 游标深分页、透出原生 `OpenSearchClient`） |
| `impl.DefaultOpenSearchService` | 基于 `OpenSearchClient` 的默认实现（将 `IOException` 统一包装为 `OpenSearchException`） |
| `spi.IndexConfigurable` | 索引声明 SPI，各业务域实现并注册为 Bean 即可在启动时自动建索引 |
| `initializer.OpenSearchIndexInitializer` | 启动索引初始化器（基于 SLF4J 日志，单索引失败不阻断应用启动） |
| `config.OpenSearchAutoConfiguration` | 条件自动装配 `OpenSearchClient`（附带停机关闭 Transport 钩子）、`OpenSearchService`、`OpenSearchIndexInitializer` |
| `config.OpenSearchProperties` | 配置绑定类（前缀 `cat.opensearch`） |

## 配置项（`cat.opensearch`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `enabled` | `true` | 是否启用 OpenSearch 自动装配（离线单测或未启用环境设为 `false`） |
| `scheme` | `https` | 单节点协议（`http` / `https`，`uris` 非空时忽略） |
| `host` | `localhost` | 单节点主机名（`uris` 非空时忽略） |
| `port` | `9200` | 单节点端口（`uris` 非空时忽略） |
| `uris` | `[]` | 多节点地址列表（如 `["https://node1:9200"]`），非空时优先于 `scheme/host/port` |
| `username` / `password` | 空 | Basic Auth 凭据（留空时不启用认证，生产通过环境变量注入） |
| `index-prefix` | `""` | 索引名前缀（如 `${spring.application.name}_dev_`），用于多环境/多服务隔离 |
| `insecure-skip-tls-verify` | `false` | 是否跳过 HTTPS 证书与主机名校验（**仅限自签名开发环境，生产严禁开启**） |
| `connect-timeout` | `5s` | 建立连接超时 |
| `socket-timeout` | `30s` | 请求读取/响应超时 |
| `init-indices-on-startup` | `true` | 应用启动时是否自动执行 `IndexConfigurable` 建索引 |

## 使用注意

- **原生高级检索**：KNN 向量检索、Hybrid 联合检索、聚合或 Bulk 批处理可通过 `openSearchService.getClient()` 直接使用原生 `OpenSearchClient`。
- **事务一致性**：写库后同步写入/更新/删除 OpenSearch 文档属于外部副作用，务必在 `TransactionUtils.afterCommit(...)` 内执行（或通过消息队列异步同步）。
- **时间格式兼容**：内部专用 `ObjectMapper` 默认按 `yyyy-MM-dd HH:mm:ss` 输出 `LocalDateTime`，反序列化兼容空格格式、ISO-8601 与毫秒时间戳。
