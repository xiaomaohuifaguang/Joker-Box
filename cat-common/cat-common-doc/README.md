# cat-common-doc

OpenAPI 3.1 / Knife4j Next 文档自动配置 Starter，统一管理文档元信息、安全鉴权方案与 Schema 序列化对齐。

## 核心组件

| 类 | 说明 |
|---|---|
| `config.DocAutoConfiguration` | 仅在 Servlet Web 环境生效：装配 `OpenAPI` 元信息（Bearer HTTP + `X-API-Key` 安全方案）、静态资源映射（`/doc.html`、`/webjars/**`、`/favicon.ico`）与 `catSchemaPropertyCustomizer` |
| `config.DocProperties` | 文档元信息配置绑定（前缀 `cat.doc`） |

## 配置项（`cat.doc`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `title` | `Joker-Box API` | 文档标题 |
| `description` | `Joker-Box 接口文档` | 文档描述 |
| `version` | `1.0.0` | 文档版本号 |
| `contact-name` / `contact-url` / `contact-email` | 内置默认值 | 联系人信息（`contact-url` 为空串时不会写入文档以符合 OAS 3.1 URI 规范） |

## Schema 对齐与 OAS 3.1 约束

- `catSchemaPropertyCustomizer` 自动将 `LocalDateTime` / `LocalDate` / `LocalTime` 与包装类型 `Long.class` 的 OpenAPI Schema 对齐到 `cat-common-web` 的 Jackson 输出格式（基本类型 `long` 保持 `integer/int64`）。
- 业务服务在各自配置中通过 `springdoc.group-configs` 按业务域划分 Knife4j 分组。
