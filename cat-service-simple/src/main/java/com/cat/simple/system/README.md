# system（RBAC 权限核心域）

负责用户、角色、统一权限资源（目录/菜单/非菜单路由/操作）、组织机构与 API 路径管理，是整个服务的 RBAC 数据与鉴权计算中心。

## 涉及数据表与路由

- **主表**：`cat_user`、`cat_user_extend`、`cat_role`、`cat_permission`、`cat_org`、`cat_api_path`
- **关联表**：`cat_user_role`、`cat_org_user`、`cat_role_permission`、`cat_permission_api`、`cat_role_api`
- **路由前缀**：`/user`、`/role`、`/permission`、`/org`、`/apiPath`（Knife4j 分组：`01-系统管理`）
- **API 自动同步配置（`cat.api-path-sync`）**：`ApiPathScanner` + `ApiPathSyncRunner` 支持通过 `cat.api-path-sync.enabled=true` 在启动时自动扫描同步（默认 `false`），或调用 `POST /apiPath/sync` 手动触发当前服务全量同步；支持通过 `base-packages` 限定扫描包前缀（默认 `["com.cat"]`），白名单自动对齐 `cat.security.whitelist`。

## 缓存 Key 清单（均自动拼接 `joker-box:` 前缀）

| 常量 | Key 模板 | 结构 | TTL |
|---|---|---|---|
| `UserConstants.LOGIN_USER` | `login:user:{userId}` | String (JSON) | 7 天 |
| `UserConstants.USER_TOKENS` | `token:{userId}` | ZSet（`jti -> expireAtMillis`） | 7 天 |
| `UserConstants.USER_EXTEND` | `user:extend:{userId}` | String (JSON) | 7 天 |
| `RoleConstants.ALL_ROLES` | `role:all` | String (List) | 6 小时 |
| `RoleConstants.API_PATH_AUTH` | `role:api:auth` | Hash（`{server}:{path}` → `{publicAccess, loginAccess, adminLoginAccess, allowedRoleIds}`） | 6 小时 |
| `PermissionConstants.ALL_PERMISSIONS` | `perm:all` | String (List) | 7 天 |
| `PermissionConstants.ROLE_PERMISSIONS` | `role:perms` | Hash（`{roleId}` → `List<Integer>`） | 7 天 |
| `OrgConstants.ORG_TREE` | `org:tree` | String (Tree) | 24 小时 |

## 域内业务红线

- **系统内置保护**：超管用户（`ID = 1`）不可删除、不可撤销超管角色（`roleId = 1`）；内置角色（`roleId = 1 / 2`，`RoleVO.builtIn = true`）不可删除；`roleId = 1`（`RoleVO.permissionReadonly = true`）保存时仅允许改名，静默忽略 `admin` / `apiPathTree` / `permissionIds` 覆写；组织根虚拟节点为 `-1`（`全部`）；权限树统一 `parentId = 0` 并以 `scope`（`ADMIN` / `FRONT`）区分端。
- **超管内部判定与 `admin` 分离**：超管仅后端内部识别（`userId == 1` 或 `roleIds` 含 `1`），不向前端暴露 `superAdmin` 字段；`myAccess` 对内部超管全量下发该 `scope` 已配置且有效启用的 `menus`/`routes`/`actionCodes`，接口鉴权直接放行。`LoginUser.admin` 仅负责 `/console` 准入与业务管理特权，绝不跳过路由/操作/API 鉴权。
- **`ADMIN` 端安全边界**：`scope = ADMIN` 严禁配置 `accessMode = PUBLIC`；`GET /permission/myAccess?scope=ADMIN` 对匿名与非 `admin` 用户返回空快照；`ADMIN` + `LOGIN` 绑定的 API 仅对 `loginUser.isAdmin()` 放行。
- **权限节点约束与停用推导**：四类节点 `DIR`/`MENU`/`ROUTE`/`ACTION`，`ACTION` 为严格叶子节点且 `code` 全局唯一；`POST /permission/toggleStatus` 仅修改目标节点自身 `status`，运行期基于 `ALL_PERMISSIONS` 内存推导 `effectiveEnabled`；删除仅含 `ACTION` 子节点时需显式传 `cascadeActions=true`。
- **角色授权与防提权**：`RoleSaveDTO.permissionIds` 全端合并提交，后端仅保留 `ROLE` 节点并自动补齐 `ROLE` 祖先链；`GET /permission/roleChoose` 拆分 `checkedIds`（实质节点独立勾选 + 全选 `DIR`）与 `halfCheckedIds`（半选 `DIR`）。
- **ID 类型约定**：User / Role / Org / Permission 主键与 `cat_permission.create_by` 统一 `Integer`。
- **清缓存边界**：绑定/解绑角色或机构仅清 `LOGIN_USER`（不踢下线）；重置密码清 `LOGIN_USER + USER_TOKENS`；删除用户清全部 3 项用户缓存；修改 `ApiPath` / `Role` / `Permission` 关系或状态后均在 `afterCommit` 清理相关缓存。
- **兼容细节**：`GET /user/selectorUserWithInfo` 允许空串或省略 `search` 返回默认前 10 条；`POST /user/selectorByScope` 支持按部门（含子部门展开）、角色、当前用户所属部门与关键字筛选活跃用户（返回附带 `orgIds`/`orgNames`/`deleted`）；`POST /org/selectorInitByIds` 基于 `ORG_TREE` 缓存 0 SQL 批量回显机构路径（已删除项返回 `deleted=true` 兜底）；`RoleSaveDTO` / `PermissionSaveDTO` 的 `apiPathTree` 通过包装类型 `Boolean roleBind` 同时兼容“仅传选中项”与“传全量树”。
