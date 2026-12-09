# cat-common-security

无状态安全鉴权 Starter，基于 Spring Security 构建统一的凭证提取、标准登录态与可插拔权限判定底座。

## 核心组件与 SPI

| 类 | 说明 |
|---|---|
| `spi.TokenAuthenticator` | **认证 SPI（业务服务实现）**：解析 `AuthCredential`（Bearer Token / API-Key）并返回 `LoginUser` |
| `spi.EndpointAuthorizer` | **授权 SPI（业务服务可选实现）**：按 `(LoginUser, serviceName, httpMethod, servletPath)` 判定是否放行；未提供时默认要求已登录 |
| `model.LoginUser` | 标准化登录用户信息（`userId`、`username`、`nickname`、`roleIds`、`orgIds`、`admin`，ID 统一 `Integer`） |
| `model.AuthCredential` | 统一认证凭证封装（支持 `Authorization: Bearer ...` 与 `X-API-Key`） |
| `util.SecurityUtils` | 业务层统一读取当前登录用户/ID/角色的工具类 |
| `filter.TokenAuthenticationFilter` | 无状态认证过滤器 |
| `handler.JsonAuthenticationEntryPoint` / `JsonAccessDeniedHandler` / `SecurityExceptionHandler` | 统一输出 `401` / `403` 的 `HttpResult` JSON |
| `config.SecurityAutoConfiguration` / `SecurityProperties` | 自动装配无状态 `SecurityFilterChain`、占位 `AuthenticationManager`（阻止默认随机密码用户）与配置绑定（前缀 `cat.security`） |

## 配置项（`cat.security`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `enabled` | `true` | 是否开启鉴权拦截（设为 `false` 时全部放行） |
| `whitelist` | `[]` | 业务侧额外免登录路径（底座已内置 `/doc.html`、`/webjars/**`、`/favicon.ico`、`/v3/api-docs/**`、`/actuator/health`、`/error` 与 `OPTIONS` 预检） |

## 接入方式

业务服务只需注册 `TokenAuthenticator`（必选）、`EndpointAuthorizer`（可选）与自定义 `PasswordEncoder`（可选，默认 `BCryptPasswordEncoder`）Bean 即可接入完整鉴权链。
