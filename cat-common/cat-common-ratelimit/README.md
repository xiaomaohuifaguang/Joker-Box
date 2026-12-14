# cat-common-ratelimit

基于 Redis Lua 原子脚本与本地内存双引擎的分布式限流公共 Starter，支持**声明式注解（`@RateLimit` / `@RateLimits`）+ YAML 全局/路径规则 + 编程式 API（`RateLimiterService`）**三种接入方式，内置熔断降级、IP 白名单、安全 SpEL 与可选 Micrometer 指标。

## 生效优先级与组合规则（方案 A）

1. **YAML 全局/路径规则 vs 注解（默认叠加）**：请求先经 `RateLimitInterceptor` 校验命中的全局/路径规则，再经 `RateLimitAspect` 校验方法/类上的 `@RateLimit` 注解，默认全部通过才放行（防止业务注解意外绕过全站兜底）。
2. **显式豁免全局规则**：接口需要放宽高于全局上限时，可在注解上声明 `@RateLimit(..., ignoreGlobal = true)`，或将路径加入全局规则的 `exclude-patterns`。
3. **YAML 同名覆写（YAML > 注解/编程式）**：在 `cat.ratelimit.overrides.<name>` 中配置同名规则，可不改代码动态调大、调小配额/窗口/算法，或设 `enabled: false` 临时关闭。
4. **同层多规则（细粒度优先叠加）**：`@RateLimits` 或多条命中的全局规则按 `SPEL -> CUSTOM -> USER -> USER_OR_IP -> IP -> GLOBAL` 顺序校验，任一触发立即拒绝，不浪费更粗粒度配额。

## 核心组件与 SPI

| 类 | 说明 |
|---|---|
| `annotation.RateLimit` / `RateLimits` | 声明式限流注解（支持单方法叠加多维规则、`ignoreGlobal` 与 `skipAdmin`） |
| `service.RateLimiterService` | 编程式限流门面（`tryAcquire` / `acquireOrThrow`），自动融合 YAML `overrides` |
| `engine.RedisRateLimitEngine` | Redis Lua 原子引擎（令牌桶 / 滑动窗口 / 固定窗口），单 Key 且强制有限 `PEXPIRE` |
| `engine.LocalRateLimitEngine` | 本地内存引擎（单机模式与 Redis 故障降级共用，内置容量上限与驱逐防 OOM） |
| `aop.RateLimitAspect` | `@RateLimit` / `@RateLimits` 切面 |
| `web.RateLimitInterceptor` | YAML 路径/全局规则拦截器（跳过 `ASYNC` / `ERROR` / `OPTIONS` 与文档健康检查路径） |
| `spi.RateLimitSubjectProvider` | 请求主体 SPI（获取 `userId` / `isAdmin` / `clientIp`；自动桥接 Web 与 Security） |
| `spi.RateLimitKeyResolver` | `CUSTOM` 维度自定义键解析 SPI |
| `spi.RateLimitRuleProvider` | 全局/路径规则来源 SPI（默认读取 YAML，可替换为数据库动态规则） |

## Redis Key 规范

```text
{spring.application.name}:ratelimit:{algorithm}:{ruleName}:{subjectKey}
```

- `algorithm`：`tb`（令牌桶）/ `sw`（滑动窗口）/ `fw`（固定窗口）；
- 全部 Lua 脚本在写入同时原子执行 `PEXPIRE`，严格满足仓库**零永不过期 Key** 红线；
- 动态值经过 `KeySanitizer` 清洗，含非法字符或超长（> 64 字符）自动转为固定长度 SHA-256 摘要。

## 核心配置项（`cat.ratelimit`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `enabled` | `true` | 总开关（离线测试可设为 `false`） |
| `mode` | `REDIS` | `REDIS`（优先分布式，无 Redis 回退本地）或 `LOCAL`（强制本地内存） |
| `default-fallback` | `LOCAL` | Redis 故障/熔断时的默认降级策略：`LOCAL` / `ALLOW` / `DENY` |
| `default-message` | `请求过于频繁，请稍后再试` | 默认限流提示语 |
| `write-headers` | `true` | 是否在响应中输出 `X-RateLimit-Limit / Remaining / Reset` |
| `trust-proxy-headers` | `false` | 是否信任 `X-Forwarded-For` / `X-Real-IP`（默认关闭防客户端伪造绕过 IP 限流） |
| `whitelist-ips` | `[]` | IP 白名单（命中直接跳过限流） |
| `max-local-keys` | `100000` | 本地内存引擎最大 Key 容量上限 |
| `circuit-breaker.failure-threshold` / `open-seconds` | `5` / `15` | Redis 连续失败熔断阈值与半开冷却秒数 |
| `global-rules` | `[]` | 全局/路径限流规则列表 |
| `overrides` | `{}` | 按规则 `name` 覆写注解或编程式参数（支持 `enabled` / `permits` / `window` / `algorithm` 等） |
