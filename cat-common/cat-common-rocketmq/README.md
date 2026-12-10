# cat-common-rocketmq

基于官方 `rocketmq-spring-boot-starter` 的 RocketMQ 增强 Starter，提供 Topic 前缀隔离、MDC `X-Trace-Id` 链路透传、统一 `LocalDateTime` Jackson 序列化增强与带链路恢复的消费者基类。

## 核心组件

| 类 | 说明 |
|---|---|
| `RocketMqService` | 统一发送接口（同步、顺序、延迟、异步、单向，支持 `topic:tag` 自动加前缀、业务 `KEYS` 与 `X-Trace-Id` 透传） |
| `impl.DefaultRocketMqService` | 基于 `RocketMQTemplate` 的默认实现（异步发送默认内置带 `traceId` 的日志回调） |
| `listener.AbstractRocketMqListener<T>` | 消费者抽象基类（自动恢复 `X-Trace-Id` MDC、多格式时间兼容反序列化、异常结构化日志并重抛触发重试） |
| `config.RocketMqAutoConfiguration` | 在官方 `RocketMQAutoConfiguration` 之后条件装配 `RocketMqService`，并增强 `RocketMQMessageConverter` 的 Jackson 时间支持 |
| `config.RocketMqProperties` | 平台增强配置属性（前缀 `cat.rocketmq`） |

## 配置项

- **官方连接配置（`rocketmq.*`）**：`rocketmq.name-server`、`rocketmq.producer.group`、`rocketmq.producer.send-message-timeout`、`rocketmq.producer.retry-times-when-send-failed` 等沿用官方规范；未配置 `rocketmq.name-server` 时官方与本模块均自动退避。
- **平台增强配置（`cat.rocketmq.*`）**：

| 属性 | 默认值 | 说明 |
|---|---|---|
| `enabled` | `true` | 是否启用平台 RocketMQ 增强装配（离线单测可设 `false`） |
| `topic-prefix` | `""` | 逻辑 Topic 前缀（如 `${spring.application.name}_dev_`），用于多环境/多服务隔离 |
| `default-timeout-ms` | `5000` | 默认发送超时时间（毫秒） |
| `propagate-trace-id` | `true` | 是否自动将 MDC `traceId` 写入 `X-Trace-Id` 消息头 |

## 使用注意

- **事务一致性**：在 `@Transactional` 方法内发送消息时，必须放入 `TransactionUtils.afterCommit(...)` 回调中，避免事务未提交或回滚导致消费端读到脏状态。
- **消费幂等**：RocketMQ 投递遵循 At-Least-Once 语义，业务消费者必须结合 `KEYS` 或业务主键实现幂等处理。
