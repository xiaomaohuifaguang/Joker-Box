# ai（AI 模型与智能体域）

负责 AI 供应商、渠道、模型与系统提示词配置管理，以及基于 LangChain4j 的模型动态构建、文本向量化、多轮对话（同步 + SSE 流式）、多模态附件解析、工具调用（Tools）、技能集（Skills）、输入/输出守卫（Guardrails）和 QA 问答向量化入库（RocketMQ + OpenSearch）。

## 涉及数据表与路由

- **数据表**：
  - 配置域：`cat_ai_provider`、`cat_ai_channel`、`cat_ai_model`、`cat_ai_model_default`、`cat_ai_system_prompt`
  - 对话与记忆域：`cat_chat_session`、`cat_chat_message`（`files` 字段通过 `ChatAttachmentListTypeHandler` 兼容 JSON 列表读写）、`cat_ai_memory`
  - Mapper XML 位于 `resources/mapper/ai/`，均严格兼容 `joker-box-dev` 零 DDL 约束
- **OpenSearch 索引**：逻辑索引 `qa`（由 `QaIndexConfig` 注册至 `OpenSearchIndexInitializer`，IK 分词 + 1024 维 KNN 向量）
- **RocketMQ 通道**：生产端 `QaVectorProducer`（`ObjectProvider<RocketMqService>` 可选降级），消费端 `QaVectorConsumer`（继承 `AbstractRocketMqListener<QaVectorMessage>`，受 `cat.rocketmq.enabled` 控制）
- **路由前缀**：`/ai/provider`、`/ai/channel`、`/ai/model`、`/ai/systemPrompt`、`/ai/completions`（Knife4j 分组：`07-AI管理`）

## 配置项（`cat.ai`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `aes-key` | `joker-box-aes-key` | 渠道/模型 API Key 对称加密密钥（与历史库 AES-CBC 密文兼容，生产通过 `CAT_AI_AES_KEY` 注入） |
| `channel-probe-timeout-ms` | `15000` | 渠道连通性测试与远端 `/models` 拉取超时时间（毫秒） |
| `log-model-requests` | `false` | LangChain4j 是否输出模型请求/响应日志 |
| `workspace` | `${java.io.tmpdir}/joker-box-ai-workspace` | `CommandTools` 技能命令执行隔离工作目录（可通过 `CAT_AI_WORKSPACE` 覆盖） |
| `command-tool-enabled` | `true` | 是否向大模型开放本地工作区命令工具（生产可按需关闭） |
| `model-timeout-ms` | `600000` | 上游大模型单次 HTTP 请求超时时间（毫秒，覆盖同步与流式模型，最低保底 10 秒） |
| `sse-timeout-ms` | `1200000` | SSE 流式对话连接总超时时间（毫秒，默认 20 分钟，与 MinerU 解析超时对齐） |
| `sse-heartbeat-interval-ms` | `15000` | SSE 流式对话保活心跳（`: ping\n\n`）发送间隔（毫秒，`<= 0` 关闭心跳） |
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

## 关键约束

- **密钥防泄露与防误覆盖**：`AiChannelVO` / `AiModelVO` 仅返回 `apiKeyMasked` + `hasApiKey`，严禁暴露明文或密文密钥；更新 DTO 中 `apiKey` 留空表示保留原密钥不变。
- **缓存与消息一致性**：配置变更均在 `TransactionUtils.afterCommit(...)` 清理 `DEFAULT_MODEL` 缓存；对话落盘采用编程式 `TransactionTemplate`（避免流式 SSE 持有长事务），并在 `afterCommit` 投递 QA 向量化消息。
- **SSE 长连接保活与一致性**：流式接口回写 `Cache-Control: no-cache, no-transform` 与 `X-Accel-Buffering: no`，建连毫秒级刷出 `event: meta` 首帧并按 `sse-heartbeat-interval-ms` 发送 `: ping\n\n` 心跳，耗时阶段推送 `event: status`；仅完整正常结束（推送 `[DONE]` 前）才落库会话与问答，客户端断开/超时/异常时立即取消上游 `StreamingHandle` 并清理或回滚 `DbMemoryStore` 记忆快照。
- **默认模型删除保护**：已绑定为默认模型的记录禁止删除，级联删除供应商或渠道时同样受此校验保护并整体回滚。
- **工具安全边界**：`SystemTools` 仅允许依据 `InvocationParameters` 中的 `userId` 查询当前用户非敏感资料；`CommandTools` 限制在工作区相对路径内并拦截高危命令与 Shell 元字符；`FileParseTools` 无论成功与否均在 `finally` 中清理临时文件。
