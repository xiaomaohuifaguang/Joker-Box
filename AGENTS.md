# AGENTS.md

本文件为 AI Coding Agent 在 **Joker-Box** 仓库中协作的权威总入口。

## 1. 仓库定位

- **架构分层**：公共基础设施层（`cat-common/cat-common-*`）+ 同级业务服务层（`cat-service-*`），技术栈与依赖版本以根 `pom.xml` 为准。
- **文档分层**：全仓库通用规则位于 `docs/开发规范/`；具体模块/服务/业务域的配置、表结构、缓存清单与特殊约束位于各自目录的 `README.md`。

---

## 2. 不可违背的核心红线

1. **模块与服务边界**：依赖只能单向 `cat-service-* → cat-common-* → cat-common-core`；`cat-common-*` 严禁耦合业务逻辑；同级 `cat-service-*` 严禁直连对方模块、Mapper 或私有表。
2. **数据库兼容**：严格遵守所属服务 `README.md` 的数据库策略（例如 `cat-service-simple` 严禁任何 DDL 变更）。
3. **模型严格分离**：严禁在 Controller 入参或出参中直接暴露 `*DO`，严禁在 `*VO` 中暴露密码哈希或敏感密钥。
4. **缓存与事务安全**：Redis 严禁写入永不过期 Key；所有写库后的缓存清理或外部副作用必须放入 `TransactionUtils.afterCommit(...)`；使用 `getOrLoad` 的数据在新增/恢复时也必须清缓存。
5. **统一日志框架**：全仓库强制使用 Log4j2，新增任何传递 `spring-boot-starter-logging` 的 Starter（含测试 Starter）必须显式 `<exclusion>` 排除。
6. **离线构建保障**：`mvn test` / `mvn package`（不加 `-DskipTests`）必须 100% 离线通过；依赖外部 MySQL/Redis 的测试必须命名为 `*IT.java` 并标注 `@Tag("integration")`。
7. **文档按需同步**：完成改动前自检是否影响了模块/域结构、配置项、缓存 Key、线程池、鉴权边界或核心规则；如涉及上述变更，同步更新对应文档，纯内部实现调整或 Bug 修复无需改动文档。
8. **Git 操作约束**：不得擅自执行 `git commit` / `git push` / `git reset` 等 Git 变更操作；仅在用户明确指示或确认后方可执行。

---

## 3. 全局开发规范（按任务按需读取）

执行对应任务前，务必先阅读匹配的规范文档：

| 涉及任务 | 必读规范 |
|---|---|
| 新增模块/服务、调整依赖、改 `pom.xml` | [01-架构总览与模块边界](docs/开发规范/01-架构总览与模块边界.md) |
| 建包、划分 Controller/Service/Mapper、放置 XML 或 `README.md` | [02-包名与分层规范](docs/开发规范/02-包名与分层规范.md) |
| 编写 `DO` / `DTO` / `VO` / `Convert`、确定 ID 或 `Long`/`long` 类型 | [03-实体与模型拆分规范](docs/开发规范/03-实体与模型拆分规范.md) |
| 编写或修改类/方法/字段注释与 Javadoc | [04-注释与Javadoc规范](docs/开发规范/04-注释与Javadoc规范.md) |
| 编写接口、分页/响应、Jackson/OpenAPI 对齐、链路与审计日志 | [05-接口序列化与审计规范](docs/开发规范/05-接口序列化与审计规范.md) |
| 涉及登录鉴权、JWT、白名单或任何 Redis 缓存操作 | [06-安全鉴权与缓存规范](docs/开发规范/06-安全鉴权与缓存规范.md) |
| 编写异常处理、事务回调、异步线程池或新增 `cat.*` 配置 | [07-事务并发与配置规范](docs/开发规范/07-事务并发与配置规范.md) |
| 编写或调整 L1 单元测试、Web 切片或 L2 联调测试 | [08-测试分层与样板规范](docs/开发规范/08-测试分层与样板规范.md) |
| 新建同级服务或迁移新业务域完整自检 | [开发规范总览与 Checklist](docs/开发规范/README.md) |

---

## 4. 模块与业务域文档协同

- **改前先读就近 `README.md`**：修改任何 `cat-common-*`、`cat-service-*` 或业务域前，先阅读对应目录的 `README.md`，了解该域的数据表、缓存 Key、配置项与特殊约束。
- **改后按需同步文档**：仅当本次改动影响到文档中登记的信息时才顺手更新，避免为纯内部实现改动制造无意义文档变更：
  - 新增/删除子模块或业务域 → 更新根目录 `README.md`、`cat-common/README.md` 或所属服务 `README.md`，并为新模块/新域补充 `README.md`；
  - 新增/修改 `cat.*` 配置项、`CacheKey`、数据表映射、路由前缀、白名单、线程池参数或域内业务约束 → 更新对应模块/域的 `README.md`；
  - 调整全仓库通用工程规则 → 更新 `docs/开发规范/` 对应文档。
