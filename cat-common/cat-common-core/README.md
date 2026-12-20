# cat-common-core

全仓库最底层的公共核心包，无重框架依赖，被所有 `cat-common-*` 与 `cat-service-*` 直接或传递依赖。

## 核心组件

| 包 / 类 | 说明 |
|---|---|
| `exception.BaseBusinessException` | 统一业务异常基类，默认状态码 `HttpResultStatus.ERROR (-1)`，支持自定义状态码 |
| `exception.RateLimitException` | 限流异常（状态码 `429`），携带配额上限、剩余量、重试秒数及标准响应头常量 |
| `model.response.HttpResult<T>` | 统一接口响应体（`code`、`data`、`msg`、`timestamp`） |
| `model.response.HttpResultStatus` | 标准状态码枚举（`200` / `-1` / `400` / `401` / `403` / `404` / `429` / `500`） |
| `model.page.PageQuery` | 分页查询入参基类（`current` 默认 1、`size` 默认 10 且安全上限 100、`search`） |
| `model.page.PageResult<T>` | 与持久层框架解耦的统一分页出参（支持 `.map(...)` 转换） |
| `model.page.CursorQuery` | 游标分页查询入参基类（`cursor` 不透明令牌、`size` 默认 20 且安全上限 100、`search`） |
| `model.page.CursorResult<T>` | 与持久层/检索引擎解耦的统一游标分页出参（`records`、`hasMore`、`nextCursor`、`size`，支持 `.map(...)` 转换） |
| `model.page.CursorCodec` | 零依赖 Base64URL 游标编解码工具（支持多类型排序元组、单主键及 `(LocalDateTime, id)` 复合游标，OpenSearch 与 MySQL 双向互通） |
| `model.SelectOption` | 通用下拉选项视图对象 |
| `model.Cascade` | 通用级联选择器视图对象 |

## 维护注意

- 仅以 `<optional>true</optional>` 引入 `swagger-annotations-jakarta`，确保核心模型既可带 `@Schema` 注解又不强制绑定 SpringDoc。
- 在 `HttpResult`、`PageQuery` 等公共模型中新增非序列化辅助方法（如 `isSuccess()`、`getSafeCurrent()`）时，必须同时标注 `@JsonIgnore` 与 `@Schema(hidden = true)`。
