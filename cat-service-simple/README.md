# cat-service-simple

Joker-Box 核心综合业务服务（`spring.application.name = joker-box`，默认端口 `10251`，上下文路径 `/joker-box`）。

## 服务级红线与约束

- **数据库与 DDL 演进**：以当前新库表结构为准，DDL 变更新增或拆分表时需同步更新对应业务域 `README.md` 的数据表映射（禁止依赖 Flowable/Hibernate 自动改表）。
- **鉴权与文档**：默认开启 `cat.security.enabled=true`，接口文档地址 `http://localhost:10251/joker-box/doc.html`（已按业务域分组 `00-全部接口` ~ `14-系统提示`）。
- **日志**：统一使用 Log4j2（`src/main/resources/config/log4j2.xml`），所有 Starter 均排除 Logback。

## 目录与业务域索引

| 目录 | 定位 | 详细文档 |
|---|---|---|
| `config/` | 服务级共享配置（MyBatis 扫描、密码编码器兼容、线程池舱壁配置） | [README](./src/main/java/com/cat/simple/config/README.md) |
| `system/` | RBAC 核心域：用户、角色、统一权限资源（目录/菜单/路由/操作）、组织机构、API 路径管理 | [README](./src/main/java/com/cat/simple/system/README.md) |
| `auth/` | 认证鉴权域：登录/注册/登出、JWT 多端令牌、个人资料与头像、Security SPI | [README](./src/main/java/com/cat/simple/auth/README.md) |
| `mail/` | 邮件域：FreeMarker 模板渲染、验证码防刷、异步发送与发送记录 | [README](./src/main/java/com/cat/simple/mail/README.md) |
| `file/` | 文件域：MinIO/S3 流式上传、Range 分片下载、普通文件与头像管理 | [README](./src/main/java/com/cat/simple/file/README.md) |
| `log/` | 审计日志域：HTTP 请求 AOP 脱敏采集、异步落库与分页查询 | [README](./src/main/java/com/cat/simple/log/README.md) |
| `codetable/` | 数据字典域：平铺/树形码表与码表项管理、选项缓存查询 | [README](./src/main/java/com/cat/simple/codetable/README.md) |
| `ai/` | AI 模型与智能体域：供应商/渠道/模型/系统提示词配置、多轮对话（同步+SSE流式）、多模态附件、工具/技能/守卫与 QA 向量化 | [README](./src/main/java/com/cat/simple/ai/README.md) |
| `gandashi/` | 干大事论坛域：主贴发布与 OpenSearch 全文/向量检索、RocketMQ 异步向量化与二级楼中楼评论 | [README](./src/main/java/com/cat/simple/gandashi/README.md) |
| `task/` | 定时任务与启动初始化域：基于 `cat-common-schedule`（ShedLock）的审计日志每日归档与基础权限启动幂等初始化 | [README](./src/main/java/com/cat/simple/task/README.md) |
| `stat/` | 统计中心域：用户概览、近 N 天注册趋势与接口请求 Top N 只读聚合统计 | [README](./src/main/java/com/cat/simple/stat/README.md) |
| `rapiddev/` | 代码生成域：基于 `information_schema` 与 FreeMarker 生成符合全局规范的前后端双树全套代码与单测骨架 | [README](./src/main/java/com/cat/simple/rapiddev/README.md) |
| `form/` | 动态表单域：表单设计、多版本发布/停用快照、嵌套联动引擎、19 种字段校验、表单实例与字段/分组模板库 | [README](./src/main/java/com/cat/simple/form/README.md) |
| `process/` | 流程管理域：基于 Flowable 的画布编译与发布、多版本回滚、10 种审批策略、独立网关条件引擎、任务流转与退回引擎 | [README](./src/main/java/com/cat/simple/process/README.md) |
| `website/` | 网站收藏域：书签分组聚合、多字段分页检索与增删改查 | [README](./src/main/java/com/cat/simple/website/README.md) |
| `systemprompt/` | 系统提示域：全站系统公告/提示维护与生效中提示查询 | [README](./src/main/java/com/cat/simple/systemprompt/README.md) |

## 测试与运行

- **本地配置**：复制本目录 `.env.example` 为 `.env` 填写本机 MySQL / Redis / MinIO / OpenSearch / RocketMQ / 邮件配置（已被根 `.gitignore` 忽略，`application.yaml` 自动加载）。
- **离线单测（L1）**：`mvn test` 自动执行全部 `*Test` / `*WebTest`（使用 `application-test.yaml`，跳过 `@Tag("integration")`）。
- **联调测试（L2）**：在 IDEA 中按需单独运行 `*IT`（`UserMapperIT`、`RedisCacheServiceIT`），默认继承 `dev` 并支持在 `application-test.yaml` 覆写连接信息。
- 测试样板参考 `system` 域下的 `User` 三层测试与 `src/test/java/com/cat/simple/support/` 元注解。
