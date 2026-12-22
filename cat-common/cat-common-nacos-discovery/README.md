# cat-common-nacos-discovery

基于 **Spring Cloud Alibaba Nacos Discovery + Spring Cloud LoadBalancer** 的服务注册与发现底座（Servlet 业务服务与未来 WebFlux 网关通用）。

## 核心能力

- **Log4j2 兼容与日志防劫持**：依赖层面统一排除 `spring-boot-starter-logging`、`logback-classic`、`logback-core` 与 `commons-logging`，同时通过 `NacosDiscoveryLoggingEnvironmentPostProcessor` 在 `ConfigDataEnvironmentPostProcessor` 之前默认注入 `nacos.logging.default.config.enabled=false`（与配置中心模块幂等兼容），避免 Nacos Client 劫持或干扰全仓 Log4j2。
- **实例元数据增强**（`NacosDiscoveryAutoConfiguration`）：在所有 Bean 绑定完成后自动向实例 `metadata` 注入 `startup-time`、可选 `app-version` 及自定义标签（不覆盖原生配置同名 Key）。
- **离线/单机友好**：原生设置 `spring.cloud.nacos.discovery.enabled=false` 时自动静默退避，零网络访问。

## 配置项

| 属性 | 默认值 | 说明 |
|---|---|---|
| `spring.cloud.nacos.server-addr` | `127.0.0.1:8848` | Nacos 注册中心地址 |
| `spring.cloud.nacos.discovery.enabled` | `true`（`simple` 默认通过 `.env` 置 `false`） | 是否启用 Nacos 注册发现 |
| `cat.nacos.discovery.inject-metadata` | `true` | 是否注入平台实例元信息 |
| `cat.nacos.discovery.version` | 空 | 可选服务版本号（写入 `app-version` 元数据） |
| `cat.nacos.discovery.metadata.*` | `{}` | 附加实例元数据键值对 |
