# rapiddev（代码生成域）

基于数据库 `information_schema` 元数据与 FreeMarker 模板，一键生成符合 Joker-Box 全局开发规范的业务域标准骨架代码，支持在线目录树预览（顶层区分 `backendTree` / `frontendTree`，仅折叠纯中间空目录、文件独立成叶）与 ZIP 打包下载。

## 涉及数据表与路由

- **元数据视图**：只读查询 `information_schema.TABLES` 与 `information_schema.COLUMNS`（Mapper XML 位于 `resources/mapper/rapiddev/RapidDevelopmentMapper.xml`，全程 `#{}` 预编译参数，杜绝 `${}` SQL 注入）
- **模板位置**：后端 `src/main/resources/templates/rapiddev/backend/`（14 个），前端 `src/main/resources/templates/rapiddev/frontend/`（5 个）
- **路由前缀**：`/rapidDevelopment`（Knife4j 分组：`10-代码生成`）

## 生成产物清单

| 分组 | 文件 | 说明 |
|---|---|---|
| `backend` | `DO`、`CreateDTO`、`UpdateDTO`、`QueryDTO`、`VO`、`Convert`、`Mapper`、`Mapper.xml`、`Service`、`ServiceImpl`、`Controller` | 严格模型拆分、自动识别 `@TableLogic`/`FieldFill`、剔除敏感列、`BIGINT -> Long / TS string` |
| `doc` | `README.md` | 业务域说明文档模板 |
| `test` | `ServiceImplTest`、`ControllerWebTest` | 可选单测骨架（`includeTests=true` 默认开启） |
| `frontend` | `types/{kebab}.ts`、`lib/api/{var}.ts`、`hooks/use{Entity}Page.ts`、`app/console/{kebab}/_components/{Entity}FormDialog.tsx`、`app/console/{kebab}/page.tsx` | Next.js App Router + React 19 + shadcn/ui 标准 CRUD（`includeFrontend=true` 默认开启，统一挂在 `frontend/` 顶层目录下） |

## 关键约束

- `/rapidDevelopment/downloadZip` 已加入 `cat.web-log.exclude-paths`，避免将 ZIP 二进制响应写入审计日志表。
