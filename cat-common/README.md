# cat-common

`cat-common` 是 Joker-Box 仓库的公共基础设施 Starter 聚合模块，为所有同级 `cat-service-*` 业务服务提供统一、零业务耦合的底座能力。

## 子模块一览

| 模块 | 职责定位 | 配置前缀 | 详细文档 |
|---|---|---|---|
| `cat-common-core` | 异常、统一响应 `HttpResult`、分页与通用下拉/级联模型 | 无 | [README](./cat-common-core/README.md) |
| `cat-common-mybatis-plus` | 分页/防全表拦截器、字段自动填充、分页与事务回调工具 | 无 | [README](./cat-common-mybatis-plus/README.md) |
| `cat-common-cache` | 统一缓存抽象、多服务前缀隔离、防击穿/穿透/雪崩与熔断降级 | `cat.cache` | [README](./cat-common-cache/README.md) |
| `cat-common-s3` | 基于 AWS SDK v2 的 S3/MinIO 对象存储封装 | `cat.s3` | [README](./cat-common-s3/README.md) |
| `cat-common-opensearch` | 基于官方 Java 客户端的 OpenSearch 客户端、CRUD/分页封装与索引初始化 SPI | `cat.opensearch` | [README](./cat-common-opensearch/README.md) |
| `cat-common-rocketmq` | 基于官方 Starter 的 RocketMQ 发送封装、链路追踪透传、时间序列化增强与消费者基类 | `cat.rocketmq` | [README](./cat-common-rocketmq/README.md) |
| `cat-common-schedule` | 基于 Spring Scheduling + ShedLock 的多线程定时调度、链路注入与 Redis 分布式锁 | `cat.schedule` | [README](./cat-common-schedule/README.md) |
| `cat-common-web` | 全局异常、CORS、`X-Trace-Id` 链路追踪、Jackson 序列化与请求工具 | 无 | [README](./cat-common-web/README.md) |
| `cat-common-doc` | OpenAPI 3.1 / Knife4j Next 自动配置与 Schema 序列化对齐 | `cat.doc` | [README](./cat-common-doc/README.md) |
| `cat-common-security` | 无状态 Bearer/API-Key 认证与动态路径授权 SPI 底座 | `cat.security` | [README](./cat-common-security/README.md) |
| `cat-common-ratelimit` | 基于 Redis Lua 与本地降级双引擎的分布式限流（注解 + YAML + 编程式） | `cat.ratelimit` | [README](./cat-common-ratelimit/README.md) |
| `cat-common-nacos-discovery` | 基于 Spring Cloud Alibaba Nacos + LoadBalancer 的服务注册发现与实例元数据增强 | `cat.nacos.discovery` | [README](./cat-common-nacos-discovery/README.md) |
| `cat-common-nacos-config` | 基于 Nacos Config 的集中式动态配置中心、Log4j2 防劫持与安全刷新审计 | `cat.nacos.config` | [README](./cat-common-nacos-config/README.md) |
| `cat-common-rpc` | OpenFeign + 负载均衡 `RestClient` / `@HttpExchange` 底座、链路/鉴权透传与 `HttpResult` 错误解码 | `cat.rpc` | [README](./cat-common-rpc/README.md) |

## 模块约束

- 严禁依赖任何 `cat-service-*` 或硬编码具体业务表、角色 ID 与业务逻辑。
- 各 Starter 均通过 `AutoConfiguration.imports` 自动装配，支持按需引入、条件关闭与 `@ConditionalOnMissingBean` 覆写。
- 详细架构规则见 [01-架构总览与模块边界](../docs/开发规范/01-架构总览与模块边界.md)。
