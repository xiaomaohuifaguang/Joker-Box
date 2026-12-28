# auth（认证鉴权域）

负责账号登录、邮箱验证码注册、退出、令牌校验、当前用户信息查询、修改密码、个人资料更新、头像上传/下载，以及 `cat-common-security` 的本地 SPI 实现。

## 核心组件与路由

- **路由前缀**：`/auth`（Knife4j 分组：`02-认证授权`）
- **安全 SPI**：
  - `security.LocalTokenAuthenticator`：实现 `TokenAuthenticator`（当前支持 Bearer JWT，预留 API-Key 扩展）
  - `security.LocalEndpointAuthorizer`：实现 `EndpointAuthorizer`（6 步裁决：内部超管直放 → 自服务路径直放 → `PUBLIC` → `LOGIN` / `ADMIN_LOGIN` → `ROLE` → 默认拒绝）
- **令牌组件**：`util.JwtTokenProvider`（JJWT 0.13.0，仅载荷 `userId` / `username` / `jti` / 过期时间，不含密码哈希）
- **配置属性**：`config.AuthProperties`（前缀 `cat.auth`：`jwt-secret`、`token-expire-seconds` 默认 7 天、`max-login-devices` 默认 3）

## 关键设计与约束

- **白名单与自服务路径**：
  - 免登录白名单（`cat.security.whitelist`）：`/auth/getToken`、`/auth/register`、`/auth/mailCode`、`/auth/avatar`、`/permission/myAccess`。
  - 登录后自服务与基础读路径（`AUTHENTICATED_SELF_PATHS`）：`/auth/logout`、`/auth/userInfo`、`/auth/changePassword`、`/auth/updateUserInfo`、`/auth/avatarUpload`、`/org/getOrgTree`、`/org/selectorInitByIds`、`/user/selectorByScope`、`/user/selectorInitByIds`、`/dynamicForm/fieldTypes`、`/dynamicForm/custom/action`。
- **高频热路径零 SQL**：`GET /auth/userInfo` 完全基于 `LoginUser` + `RoleConstants.ALL_ROLES` + `OrgConstants.ORG_TREE` + `UserConstants.USER_EXTEND` 组装（已移除未使用的 `authPaths`，亦不暴露 `superAdmin`；前端按端通过 `GET /permission/myAccess?scope=ADMIN|FRONT` 拉取导航、路由与操作权限码）。
- **多端令牌淘汰**：使用 `UserConstants.USER_TOKENS` ZSet 维护每用户在线 `jti`，登录时清过期项并按 `max-login-devices` FIFO 淘汰最早设备；修改密码或修改用户名后在 `afterCommit` 清空 `USER_TOKENS` 强制重新登录。
- **第三方 OAuth2 登录**：当前阶段暂不接入。
