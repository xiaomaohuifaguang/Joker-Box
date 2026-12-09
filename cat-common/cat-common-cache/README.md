# cat-common-cache

基于 Redisson 与 Spring Data Redis 的统一缓存 Starter，屏蔽底层细节，内置多服务前缀隔离、防击穿、防穿透、防雪崩与熔断降级。

## 核心组件

| 类 | 说明 |
|---|---|
| `CacheKey` | 不可变缓存键定义（`prefix` + `ttl`），统一通过 `CacheKey.of(prefix, ttl)` 声明，支持 `.key(args...)` 动态拼接 |
| `CacheService` | 统一缓存接口：String/Object、Hash、ZSet、`CacheKey` 便捷方法及 `getOrLoad` / `getListOrLoad` |
| `impl.RedisCacheService` | 核心实现：自动拼接 `${spring.application.name}:` 前缀；`getOrLoad` 内置本机 Single-Flight + Redisson 分布式锁 + 双重检查 + 空值短缓存 + TTL 随机抖动 + 熔断降级信号量 |
| `config.CacheAutoConfiguration` | 自动装配 JSON 序列化 `RedisTemplate<String, Object>`（支持 `JavaTimeModule`）与 `CacheService` |
| `config.CacheProperties` | 配置绑定类（前缀 `cat.cache`） |

## 配置项（`cat.cache`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `lock-wait-seconds` | `3` | 分布式锁等待时间（秒） |
| `lock-lease-seconds` | `30` | 分布式锁租约时间（秒） |
| `single-flight-wait-seconds` | `5` | 本机并发合流等待时间（秒） |
| `null-ttl-seconds` | `60` | 空值防穿透短缓存 TTL（秒） |
| `jitter-min-ttl-seconds` | `60` | 启用 0~+10% 随机抖动的最小 TTL 阈值（秒） |
| `fallback-permits` / `fallback-acquire-timeout-ms` | `4` / `300` | Redis 故障降级并发许可数与获取超时 |
| `circuit-breaker-failure-threshold` / `open-seconds` | `5` / `15` | 连续失败触发熔断阈值与半开恢复秒数 |
| `degrade-log-interval-seconds` | `10` | 降级告警限频间隔（秒） |

## 使用红线

- 所有 `CacheKey` 必须配置有限 TTL，禁止写入永不过期 Key。
- 凡使用 `getOrLoad` 的数据，新增/恢复时也必须在 `TransactionUtils.afterCommit` 中删除对应 Key，清理可能存在的空值短缓存。
