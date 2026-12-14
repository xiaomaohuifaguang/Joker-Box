# cat-common-web

Web 接入层公共 Starter，统一处理全局异常、跨域、请求链路追踪、Jackson 序列化与 Servlet 工具方法。

## 核心组件

| 类 | 说明 |
|---|---|
| `config.WebAutoConfiguration` | 仅在 Servlet Web 环境生效，装配全局异常处理、CORS、最高优先级 `TraceIdFilter` 与 Jackson 定制器 |
| `advice.GlobalExceptionHandler` | 统一拦截业务异常、限流 `429`（附 `Retry-After` / `X-RateLimit-*`）、参数校验、缺参、类型不匹配、404/405 与兜底 500，转为 `HttpResult`（不泄露内部堆栈） |
| `filter.TraceIdFilter` | 以 `Ordered.HIGHEST_PRECEDENCE` 透传/生成 `X-Trace-Id`（校验安全字符集防日志注入），写入 MDC `traceId` 并回写响应头 |
| `config.WebMvcConfig` | 统一 CORS 配置，暴露 `X-Trace-Id`、`Content-Disposition` 与 `Retry-After` / `X-RateLimit-*` 响应头 |
| `util.ServletUtils` | 提取真实客户端 IP（`getClientIp`）等 Servlet 辅助方法 |

## Jackson 序列化规则

- `LocalDateTime` → `"yyyy-MM-dd HH:mm:ss"`；`LocalDate` → `"yyyy-MM-dd"`；`LocalTime` → `"HH:mm:ss"`。
- 包装类型 `Long.class` → JSON `string`（防前端精度丢失）；基本类型 `long` 保持 JSON `number`。
- 以上规则与 `cat-common-doc` 的 OpenAPI 3.1 Schema 定制器严格保持一致。
