# cat-common-rpc

服务间 HTTP / RPC 调用统一底座，同时支持 **OpenFeign** 与 **负载均衡 `RestClient` / Spring 6 `@HttpExchange`**，零业务耦合。

## 核心组件

| 类 | 说明 |
|---|---|
| `support.RpcHeaderPropagator` | 公共链路追踪与白名单请求头解析器（对齐 `cat-common-web` 的 `X-Trace-Id` / MDC `traceId` 与 `cat-common-security` 的 `Authorization` / `X-API-Key`；自动过滤 `Host` 等危险头，兼容异步/MQ/定时任务线程） |
| `feign.RpcFeignRequestInterceptor` | OpenFeign 请求拦截器，自动透传 `X-Trace-Id` 与白名单请求头 |
| `feign.RpcFeignErrorDecoder` | OpenFeign 错误解码器，下游返回非 2xx 且 Body 为标准 `HttpResult` JSON 时自动还原为 `BaseBusinessException(code, msg)` |
| `rest.RpcRestClientInterceptor` | `RestClient` 透传拦截器（与 OpenFeign 复用同一规则） |
| `rest.LoadBalancedRestClientFactory` | 独立负载均衡 `RestClient` 工厂（提供 `builder()`、`forService(name)`、`createHttpClient(name, iface)`），不覆盖 Spring Boot 默认 `RestClient.Builder`，与直连外部 HTTP 服务零冲突 |

## 配置项（`cat.rpc`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `enabled` | `true` | 是否启用平台 RPC 自动装配 |
| `propagate-trace-id` | `true` | 是否自动透传或生成 `X-Trace-Id` |
| `trace-id-header` | `X-Trace-Id` | 链路追踪请求头名 |
| `trace-id-mdc-key` | `traceId` | SLF4J MDC Key |
| `propagate-headers` | `["Authorization", "X-API-Key"]` | 允许透传至下游的请求头白名单 |
| `feign.log-level` | `BASIC` | OpenFeign 全局日志级别 |
| `feign.decode-http-result-error` | `true` | 是否启用 `HttpResult` 业务异常自动解码 |

## 使用方式

- **OpenFeign**：在业务服务配置类标注 `@EnableFeignClients(basePackages = "...")` 并声明 `@FeignClient(name = "target-service")`，透传与异常解码自动生效。
- **Spring 6 `@HttpExchange` / `RestClient`**：注入 `LoadBalancedRestClientFactory`，调用 `forService("target-service")` 或 `createHttpClient("target-service", TargetApi.class)`。
