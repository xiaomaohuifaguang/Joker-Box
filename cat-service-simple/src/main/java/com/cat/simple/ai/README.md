# ai（AI 模型与智能体域）

负责 AI 供应商、渠道、模型与系统提示词配置管理，以及基于 LangChain4j 的模型动态构建、文本向量化、多轮对话（同步 + SSE 流式）、多模态附件解析、工具调用（Tools）、技能集（Skills）、输入/输出守卫（Guardrails）和 QA 问答向量化入库（RocketMQ + OpenSearch）。

## 涉及数据表与路由

- **数据表**：
  - 配置域：`cat_ai_provider`、`cat_ai_channel`、`cat_ai_model`、`cat_ai_model_default`、`cat_ai_system_prompt`
  - 对话与记忆域：`cat_chat_session`、`cat_chat_message`（`files` 字段通过 `ChatAttachmentListTypeHandler` 兼容 JSON 列表读写；支持 `status`、`error_msg`、`parent_message_id`、`run_id`、`model_id`、`update_time` 消息状态机列及 `idx_session_status`/`idx_run_id` 索引）、`cat_ai_memory`（`messages` 为 `LONGTEXT`）
  - Mapper XML 位于 `resources/mapper/ai/`
- **OpenSearch 索引**：逻辑索引 `qa`（由 `QaIndexConfig` 注册至 `OpenSearchIndexInitializer`，IK 分词 + 1024 维 KNN 向量；文档 `_id` 使用确定性 `ansMessage.messageId` 幂等写入）
- **RocketMQ 通道**：生产端 `QaVectorProducer`（`ObjectProvider<RocketMqService>` 可选降级），消费端 `QaVectorConsumer`（继承 `AbstractRocketMqListener<QaVectorMessage>`，受 `cat.rocketmq.enabled` 控制）
- **路由前缀**：`/ai/provider`、`/ai/channel`、`/ai/model`、`/ai/systemPrompt`、`/ai/completions`（含静态流式增强路由 `/chat/resume`、`/chat/stop`、`/chat/retry`、`/chat/activeRuns`，严禁 `@PathVariable`；Knife4j 分组：`07-AI管理`）

## 配置项（`cat.ai`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `aes-key` | `joker-box-aes-key` | 渠道/模型 API Key 对称加密密钥（与历史库 AES-CBC 密文兼容，生产通过 `CAT_AI_AES_KEY` 注入） |
| `channel-probe-timeout-ms` | `15000` | 渠道连通性测试与远端 `/models` 拉取超时时间（毫秒） |
| `log-model-requests` | `false` | LangChain4j 是否输出模型请求/响应日志 |
| `workspace` | `${java.io.tmpdir}/joker-box-ai-workspace` | `CommandTools` 技能命令执行隔离工作目录（可通过 `CAT_AI_WORKSPACE` 覆盖） |
| `command-tool-enabled` | `true` | 是否向大模型开放本地工作区命令工具（生产可按需关闭） |
| `model-timeout-ms` | `600000` | 上游大模型单次 HTTP 请求超时时间（毫秒，覆盖同步与流式模型，最低保底 10 秒） |
| `sse-timeout-ms` | `1200000` | SSE 流式对话连接总超时与后台任务最大运行时长（毫秒，默认 20 分钟，与 MinerU 解析超时对齐） |
| `sse-heartbeat-interval-ms` | `15000` | SSE 流式对话保活心跳（`: ping\n\n`）发送间隔（毫秒，`<= 0` 关闭心跳） |
| `max-active-runs-per-user` | `3` | 单用户允许同时后台运行的最大不同会话生成任务数（同会话始终严禁并发） |
| `run-lease-ms` | `45000` | 集群流式生成任务执行节点存活租约 TTL（毫秒，每 1/3 周期续期，过期由其他节点接管收口） |
| `run-stream-coalesce-ms` | `60` | 写入 Redis Stream 前的增量文本微批合并窗口（毫秒，`0` 表示不合并立即写入） |
| `run-db-flush-interval-ms` | `5000` | 后台生成期间向 MySQL 周期刷盘已生成内容快照的间隔（毫秒） |
| `max-memory-messages` | `30` | `MessageWindowChatMemory` 记忆窗口保留最大消息条数 |
| `max-tool-calling-round-trips` | `10` | 单轮对话允许的最大工具调用往返次数 |
| `qa-vector-topic` | `topic_qa_vector` | QA 问答向量化逻辑 Topic（自动拼接 `cat.rocketmq.topic-prefix`） |
| `qa-vector-group` | `group_qa_vector` | QA 问答向量化逻辑消费者组（自动拼接 `cat.rocketmq.topic-prefix`） |
| `mineru.url` | `http://127.0.0.1:8000` | MinerU 文档解析服务根地址（可通过 `CAT_AI_MINERU_URL` 覆盖） |
| `mineru.connect-timeout-ms` | `5000` | MinerU 连接超时时间（毫秒） |
| `mineru.read-timeout-ms` | `1200000` | MinerU 读取超时时间（毫秒） |
| `mineru.backend` | `pipeline` | MinerU 默认解析引擎 |

## 缓存清单（`AiConstants`）

| 常量 | Key 模板（自动拼接 `${spring.application.name}:` 前缀） | 数据结构 | TTL | 说明 |
|---|---|---|---|---|
| `DEFAULT_MODEL` | `ai:model:default:{type}` | JSON Object（密态） | 1 小时 | 默认 `CHAT` / `EMBEDDING` 模型聚合配置（Redis 仅存密态 API Key，内存按需解密） |
| `CHAT_MEMORY` | `ai:chat:memory:{sessionId}` | String（LangChain4j JSON） | 30 分钟 | `RedisMemoryStore` 会话记忆存储（严禁永不过期） |
| `CHAT_SESSION_ACTIVE` | `ai:chat:session:active:{sessionId}` | String (`runId`) | 30 分钟 | 集群级单会话活跃任务原子占位锁（同会话严禁并发） |
| `CHAT_USER_RUNS` | `ai:chat:user:runs:{userId}` | Hash (`sessionId -> summary`) | 30 分钟 | 用户跨会话活跃任务索引、并发上限校验与 `ChatSessionVO.generating` 水合 |
| `CHAT_RUN_STREAM` | `ai:chat:run:stream:{runId}` | Redis Stream | 运行中 30 分钟 / 终态 60 秒 | 集群无状态增量事件流，支撑跨节点 `chat/resume` 按 `0-0` 或 `lastEventId` 续接 |
| `CHAT_RUN_LEASE` | `ai:chat:run:lease:{runId}` | String (`nodeId`) | 45 秒 | 执行节点存活租约（15 秒续期），节点宕机后由其他节点自动收口僵尸任务 |
| `CHAT_RUN_MEM_SNAPSHOT` | `ai:chat:run:mem-snapshot:{runId}` | String (JSON / 空哨兵) | 30 分钟 | 发起模型调用前的 `DbMemoryStore` 记忆快照，供跨节点 Stop/失败/宕机回滚 |
| `CHAT_RUN_CANCELLED` | `ai:chat:run:cancelled:{runId}` | String (`"1"`) | 5 分钟 | 显式停止取消标记（配合 `RTopic` `ai:chat:run:cancel` 跨节点广播） |
| `CHAT_RUN_FINALIZED` | `ai:chat:run:finalized:{runId}` | String (`outcome`) | 30 分钟 | 原子终态认领门闩，确保 `COMPLETED`/`FAILED`/`STOPPED` 唯一胜出路径 |
| `CHAT_RUN_STOPPED` | `ai:chat:run:stopped:{runId}` | String (`ChatStoppedVO` JSON) | 60 秒 | 主动停止短留标记，供多标签页/竞态 `resume` 精准推送 `event: stopped` |

## 关键约束

- **密钥防泄露与防误覆盖**：`AiChannelVO` / `AiModelVO` 仅返回 `apiKeyMasked` + `hasApiKey`，严禁暴露明文或密文密钥；更新 DTO 中 `apiKey` 留空表示保留原密钥不变。
- **缓存与消息一致性**：配置变更均在 `TransactionUtils.afterCommit(...)` 清理 `DEFAULT_MODEL` 缓存；对话落盘采用编程式 `TransactionTemplate`（避免流式 SSE 持有长事务），并在 `afterCommit` 投递 QA 向量化消息。
- **对话集群续写、停止与重试一致性（流式 & 非流式统一）**：
  - 无论 `stream=true` 或 `stream=false`，发起瞬间均原子占位同会话锁、注册 `activeRuns` 并预落库会话、`USER(COMPLETED)` 与 `ASSISTANT(STREAMING)`；后台生成任务与 HTTP SSE 连接解耦，客户端断连/刷新仅 `detach` 消费者，不中止后台任务；非流式完成后同样写入 Stream 终态帧供刷新页面无缝续接；
  - 主动调用 `POST /ai/completions/chat/stop` 才跨节点广播取消 `StreamingHandle`，并删除本轮预插 `USER` + `ASSISTANT` 消息（新会话变空同步删除空会话）、凭 Redis 快照回滚 `DbMemoryStore`、不入 QA 向量库；
  - 后台异常/超时/节点宕机租约过期时，保留 `USER` + `ASSISTANT(FAILED, error_msg)`、回滚 `DbMemoryStore`、不入 QA 向量库；`POST /ai/completions/chat/retry` 仅允许重试会话末尾 `FAILED` 消息；
  - 仅当消息到达 `COMPLETED` 且正文非空时，在终态事务 `afterCommit` 投递确定性 ID（`ansMessage.messageId`）的 QA 向量化消息。
- **默认模型删除保护**：已绑定为默认模型的记录禁止删除，级联删除供应商或渠道时同样受此校验保护并整体回滚。
- **工具安全边界**：`SecurityContextToolExecutor` 在工具执行线程中自动从 `InvocationParameters` 透传 `LoginUser`（`SecurityContext`）与 `traceId`（`MDC`），并在 `finally` 中严格恢复/清理（未传 `LoginUser` 时亦隔离为空上下文），防止线程池串号；`SystemTools` 及后续业务工具可直接使用 `SecurityUtils` 获取当前登录用户（`SystemTools.getUserInfo()` 仅查询本人非敏感资料）；`CommandTools` 限制在工作区相对路径内并拦截高危命令与 Shell 元字符；`FileParseTools` 无论成功与否均在 `finally` 中清理临时文件。
