# system（RBAC 权限核心域）

负责用户、角色、菜单、组织机构与 API 路径管理，是整个服务的 RBAC 数据与鉴权计算中心。

## 涉及数据表与路由

- **主表**：`cat_user`、`cat_user_extend`、`cat_role`、`cat_menu`、`cat_org`、`cat_api_path`
- **关联表**：`cat_user_role`、`cat_org_user`、`cat_role_menu`、`cat_role_api_path`、`cat_menu_api_path`
- **路由前缀**：`/user`、`/role`、`/menu`、`/org`、`/apiPath`（Knife4j 分组：`01-系统管理`）
- **API 自动同步配置（`cat.api-path-sync`）**：`ApiPathScanner` + `ApiPathSyncRunner` 支持通过 `cat.api-path-sync.enabled=true` 在启动时自动扫描同步（默认 `false`），或调用 `POST /apiPath/sync` 手动触发当前服务全量同步；支持通过 `base-packages` 限定扫描包前缀（默认 `["com.cat"]`），白名单自动对齐 `cat.security.whitelist`。

## 缓存 Key 清单（均自动拼接 `joker-box:` 前缀）

| 常量 | Key 模板 | 结构 | TTL |
|---|---|---|---|
| `UserConstants.LOGIN_USER` | `login:user:{userId}` | String (JSON) | 7 天 |
| `UserConstants.USER_TOKENS` | `token:{userId}` | ZSet（`jti -> expireAtMillis`） | 7 天 |
| `UserConstants.USER_EXTEND` | `user:extend:{userId}` | String (JSON) | 7 天 |
| `RoleConstants.ALL_ROLES` | `role:all` | String (List) | 6 小时 |
| `RoleConstants.API_PATH_AUTH` | `role:api:auth` | Hash（`{server}:{path}`） | 6 小时 |
| `MenuConstants.ALL_MENUS` | `menu:all` | String (List) | 7 天 |
| `MenuConstants.ROLE_MENUS` | `role:menus:{roleId}` | String (List) | 7 天 |
| `OrgConstants.ORG_TREE` | `org:tree` | String (Tree) | 24 小时 |

## 域内业务红线

- **系统内置保护**：超管用户（`ID = 1`）不可删除、不可撤销超管角色（`roleId = 1`）；默认角色（`roleId = 2`）不可解绑；组织根虚拟节点为 `-1`（`全部`）；菜单根 `-1` 为后台、`-2` 为前台。
- **ID 类型约定**：User / Role / Org / Menu 主键统一 `Integer`（仅 `cat_menu.user_id` 因原表为 `varchar` 保留 `String`）。
- **清缓存边界**：绑定/解绑角色或机构仅清 `LOGIN_USER`（不踢下线）；重置密码清 `LOGIN_USER + USER_TOKENS`；删除用户清全部 3 项用户缓存；修改 `ApiPath` / `Role` / `Menu` 权限关系后在 `afterCommit` 清理 `API_PATH_AUTH`。
- **兼容细节**：`GET /user/selectorUserWithInfo` 允许空串或省略 `search` 返回默认前 10 条；`POST /user/selectorByScope` 支持按部门（含子部门展开）、角色、当前用户所属部门与关键字筛选活跃用户（返回附带 `orgIds`/`orgNames`/`deleted`）；`POST /org/selectorInitByIds` 基于 `ORG_TREE` 缓存 0 SQL 批量回显机构路径（已删除项返回 `deleted=true` 兜底）；`RoleSaveDTO` / `MenuSaveDTO` 的 `apiPathTree` 通过包装类型 `Boolean roleBind` 同时兼容“仅传选中项”与“传全量树”。
