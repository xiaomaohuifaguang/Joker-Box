# gandashi（干大事论坛域）

负责社区主贴发布/检索/浏览计数与二级楼中楼评论管理，结合 OpenSearch 全文检索与 RocketMQ + `VectorService` 异步向量化管道。

## 涉及数据表与路由

- **数据表**：`cat_gan_da_shi_post`、`cat_gan_da_shi_comment`（均启用 `@TableLogic` 逻辑删除，Mapper XML 位于 `resources/mapper/gandashi/`，严格兼容 `joker-box-dev` 零 DDL 约束）
- **OpenSearch 索引**：逻辑索引 `gan_da_shi`（由 `GanDaShiIndexConfig` 注册，IK 分词 + 1024 维 KNN 向量）
- **RocketMQ 通道**：生产端 `GanDaShiVectorProducer`（`ObjectProvider<RocketMqService>` 可选降级），消费端 `GanDaShiVectorConsumer`（继承 `AbstractRocketMqListener<GanDaShiPostDocument>`，受 `cat.rocketmq.enabled` 控制）
- **路由前缀**：`/ganDaShiPost`、`/ganDaShiComment`（Knife4j 分组：`08-干大事论坛`）

## 配置项（`cat.gandashi`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `vector-topic` | `topic_ganDaShi_vector` | 帖子向量化逻辑 Topic（自动拼接 `cat.rocketmq.topic-prefix`） |
| `vector-group` | `group_ganDaShi_vector` | 帖子向量化逻辑消费者组（自动拼接 `cat.rocketmq.topic-prefix`） |

## 关键约束

- **事务后副作用**：发帖写库、删帖与浏览量更新均在 `TransactionUtils.afterCommit(...)` 中同步 OpenSearch 或投递 RocketMQ，避免事务回滚产生脏索引/脏消息；OpenSearch 与 RocketMQ 故障不会阻断主业务写入。
- **检索自动降级与深分页游标**：`queryPage` 优先解析 `createUsername -> userId`，在 10000 条窗口内走 OpenSearch 全文检索（排除大体积 `textEmbeddings` 字段），超过 10000 条深度分页、OpenSearch 未启用或检索异常时自动降级回查 MySQL；`cursorPage` 基于 OpenSearch 原生 `search_after` 突破 10000 条限制，不可用或故障时通过 `CursorCodec` 编码的 `(createTime, id)` 复合游标平滑降级至 MySQL Keyset 游标续接。
- **原子计数**：主贴浏览量（`incrementViewCount`）与主评论回复数（`incrementReplayCount` / `decrementReplayCount`）均采用 SQL 原子增减，避免并发丢更新。
- **行级删除权限**：删除主贴（`/ganDaShiPost/remove`）与删除评论（`/ganDaShiComment/remove`）除受外层角色 API 权限控制外，Service 层额外校验“仅作者本人或管理员可删除”，越权请求返回 `403`。
