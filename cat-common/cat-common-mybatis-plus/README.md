# cat-common-mybatis-plus

持久层公共 Starter，统一封装 MyBatis-Plus 插件、审计字段自动填充、分页转换与事务提交后回调工具。

## 核心组件

| 类 | 说明 |
|---|---|
| `config.MybatisPlusAutoConfiguration` | 自动注册 `MybatisPlusInterceptor`（`BlockAttackInnerInterceptor` 防全表更新/删除 + `PaginationInnerInterceptor(MYSQL)` 分页插件）与 `CatMetaObjectHandler` |
| `handler.CatMetaObjectHandler` | 自动填充 `createTime`、`updateTime` 与逻辑删除字段 `deleted = "0"` |
| `util.PageUtils` | `PageQuery` ↔ MyBatis-Plus `IPage` ↔ `PageResult` 互转工具 |
| `util.TransactionUtils` | 封装 `afterCommit(Runnable)` 与 `afterCompletion(Runnable)`，无活跃事务时降级为立即执行（便于纯单元测试） |

## 使用注意

- 写数据库后的缓存清理、S3 文件删除、异步通知等外部副作用统一放入 `TransactionUtils.afterCommit(...)`。
- 业务服务需自行在独立 `MybatisConfig` 上配置 `@MapperScan`，不要写在启动类上。
