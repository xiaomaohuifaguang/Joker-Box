# cat-common-nacos-config

基于 **Spring Cloud Alibaba Nacos Config** 的集中式动态配置中心底座（完全独立于注册发现与 RPC，按需引入）。

## 核心能力

- **Log4j2 兼容与日志防劫持**：依赖层面排除 Logback，同时通过 `NacosConfigLoggingEnvironmentPostProcessor` 在 `ConfigDataEnvironmentPostProcessor` 之前默认注入 `nacos.logging.default.config.enabled=false`，避免 Nacos Client 在拉取远端配置时提前加载内置 `nacos-log4j2.xml` 劫持或周期性干扰 Log4j2 输出（仍尊重 `-D`/环境变量显式覆盖）。
- **关闭即免 `import-check` 报错**：当 `spring.cloud.nacos.config.enabled=false` 且业务未显式覆盖 `import-check` 时，自动将 `spring.cloud.nacos.config.import-check.enabled` 置为 `false`，保证本地开发与离线单测零报错启动。
- **安全刷新审计日志**（`NacosConfigAutoConfiguration`）：监听 `EnvironmentChangeEvent`，仅打印变更的 Key 列表，严禁输出配置值防止密钥泄露。

## 配置项

| 属性 | 默认值 | 说明 |
|---|---|---|
| `spring.cloud.nacos.config.enabled` | `true`（`simple` 默认通过 `.env` 置 `false`） | 是否启用 Nacos 配置中心 |
| `spring.config.import` | 按需填写 | 启用时建议配置 `optional:nacos:<dataId>.yaml` |
| `cat.nacos.config.log-refresh-events` | `true` | 是否在动态刷新时记录变更 Key 清单 |
