# 全局开发策略与规范

本目录沉淀 Joker-Box 仓库的**全局工程规范**，统一适用于所有 `cat-common-*` 公共组件与所有同级 `cat-service-*` 业务服务，后续将由根目录 `AGENTS.md` 统一引用。

> **两层文档边界**：本目录只写全仓库通用规则与红线；具体某个 Starter 的配置项、某个业务服务的数据库约束、具体缓存 Key 登记表或线程池参数，统一沉淀在对应模块/业务域的 `README.md` 中。

## 约束级别说明

- **`【红线】`**：强制遵守，不可违背。
- **`【约定】`**：全仓库统一风格与工程实践，无充分理由不得偏离。
- **`【建议】`**：推荐做法，可根据具体业务复杂度权衡。

## 规范清单

| 编号 | 文档 | 核心范围 |
|---|---|---|
| 01 | [架构总览与模块边界](./01-架构总览与模块边界.md) | `cat-common-*` 与 `cat-service-*` 定位、依赖边界、依赖治理与持久层基线 |
| 02 | [包名与分层规范](./02-包名与分层规范.md) | 模块/包命名、垂直领域结构、各层职责、跨域调用与 `README.md` 放置粒度 |
| 03 | [实体与模型拆分规范](./03-实体与模型拆分规范.md) | `DO`/`DTO`/`VO`/`Convert` 拆分、ID 与数值类型规范、校验与 MapStruct 约定 |
| 04 | [注释与 Javadoc 规范](./04-注释与Javadoc规范.md) | 注释核心原则、分层必写/选写/禁写矩阵、去重规则与正反例 |
| 05 | [接口序列化与审计规范](./05-接口序列化与审计规范.md) | RPC 接口约定、统一响应/分页、Jackson 与 OpenAPI 3.1 对齐、链路与审计脱敏 |
| 06 | [安全鉴权与缓存规范](./06-安全鉴权与缓存规范.md) | Security SPI 与令牌规范、Redis 零永不过期红线、`CacheKey` 与防穿透/清缓存约定 |
| 07 | [事务并发与配置规范](./07-事务并发与配置规范.md) | 异常与 `TransactionUtils`、服务级线程池规范、`cat.*` 配置命名空间与装配避坑 |
| 08 | [测试分层与样板规范](./08-测试分层与样板规范.md) | L1 离线单测与 L2 联调测试边界、防污染机制、打包隔离与编码规范 |

---

## 新增服务 / 业务域通用 Checklist

### 新增同级业务服务（`cat-service-<name>`）

1. 在根 `pom.xml` 注册子模块，按需引入 `cat-common-*`，所有会传递 `spring-boot-starter-logging` 的 Starter 显式排除 Logback（[01](./01-架构总览与模块边界.md)）。
2. 将 `@MapperScan` 独立在 `config/MybatisConfig`，建立服务级 `config/ThreadPoolConfig` 实现 `AsyncConfigurer`（[01](./01-架构总览与模块边界.md)、[07](./07-事务并发与配置规范.md)）。
3. 在服务 `pom.xml` 配置 Surefire `<excludedGroups>integration</excludedGroups>` 并建立 `application-test.yaml`（[08](./08-测试分层与样板规范.md)）。
4. 编写服务根目录 `README.md`，明确该服务边界、数据库策略、外部依赖与启动方式。

### 在服务内新增 / 迁移业务域（`<domain>`）

1. 按垂直领域建包，Mapper XML 放入 `src/main/resources/mapper/<domain>/`（[02](./02-包名与分层规范.md)）。
2. 严格拆分 `*DO` / `*DTO` / `*VO` / `*Convert`，禁止 Controller 直接接收或返回 `DO`（[03](./03-实体与模型拆分规范.md)）。
3. 遵循 RPC 接口风格与 Jackson/OpenAPI 3.1 序列化规则，并在配置中注册 `springdoc.group-configs` 分组（[05](./05-接口序列化与审计规范.md)）。
4. 自定义配置统一挂在 `cat.<domain>` 下；所有 `CacheKey` 必带有限 TTL，写后清缓存走 `TransactionUtils.afterCommit`（[06](./06-安全鉴权与缓存规范.md)、[07](./07-事务并发与配置规范.md)）。
5. 注释遵守 [04 - 注释与 Javadoc 规范](./04-注释与Javadoc规范.md)，在域根目录补充 `README.md`。
6. 为核心业务分支、复杂 XML 与关键接口补充高价值 L1 单测与按需 L2 `*IT`（[08](./08-测试分层与样板规范.md)）。
