# process 业务域（流程管理）

基于 **Flowable 8.0.0** 的可视化流程设计、多版本发布、动态审批人解析、独立网关条件引擎与任务流转核心域。

## 职责与架构分层

- **路由前缀**：`/processDefinition`（15 个接口，定义设计/松规则保存/画布预校验/强校验发布/停用/回滚/历史版本/发起配置/发起抄送候选人与选人策略组实时预览）、`/processInstance`（9 个接口，草稿/同步发起/纯只读实例详情轨迹/申请中心流程分页与角标/审批中心已办与抄送我的分页及已读标记）、`/processTask`（15 个接口，申请中心待重提任务分页/审批中心待办·待认领·我委派的任务分页与角标含未读抄送/转办·委派·抄送·加签候选人懒加载/认领/通过/拒绝/驳回/转办/委派/回复委派/手动抄送/加签/驳回配置与可选目标）；OpenAPI 分组 **`12-流程管理`**。
- **核心包结构**：
  - `config/`：`FlowableEngineConfigurer`（仅 `flowable.process.enabled=true` 时生效，注册 Pre-parse 处理器与合并事件监听器）
  - `controller/`：`ProcessDefinitionController`、`ProcessInstanceController`、`ProcessTaskController`、`ProcessExceptionHandler`（将 `ProcessValidationException` 转为 HTTP `400` + 结构化 `data.errors`/`data.warnings`）
  - `engine/bpmn/`：`BpmnModelBuilder`（纯 Jackson 编译画布 `RawData`，仅对出线 `>= 2` 的分叉排他/包容网关生成条件，并将画布 `ccNode` 透明编译为 `ServiceTask(${processCcDelegate})`）、`BpmnValidator`（全量收集拓扑/双向 BFS 连通性与 Flowable 原生 `ProcessValidator` 校验）、`ProcessDefinitionValidator`（`POST /processDefinition/validate` 与 `deploy` 同源全量强校验，覆盖拓扑、`startEvent` 发起抄送、UserTask 含加签与多前置 `chooseMultiPolicy`、ServiceTask、`ccNode` 自动抄送、表单与字段权限、网关条件）、`BpmnModelGetter`
  - `engine/approval/`：`CandidatePoolRule`（全流程 6 处选人池统一策略组规则：组内交集 `AND`、组间保序并集 `OR`、部门 `includeSubDept` 子部门展开、顶层 `excludes` 人级集合差集）、`ApprovalContext`（`AssigneeStrategyEnum` × `ApprovalModeEnum` 双正交维度，含 `sequential_countersign` 顺序会签、转办/委派/抄送/加签 4 档范围配置、`chooseMultiPolicy` 多前置 `last/union` 聚合策略与 `StartCopyConfig`）、`AddSignState`（任务本地变量 `addSignState` 前/后加签依次审批链状态）、`ApprovalUserTaskParseHandler`（按办理模式 5 分支转译）、`CandidateResolver`（批量 ID 映射预加载 + 内存人级交并差求值与实时预览，含 `willLeaveNodeOnThisPass` 终签判定与 `prev_choose` `last/union` 聚合）、`TaskAssigneeScopeResolver`（收口转办/委派/抄送/加签 4 档范围校验与弹窗候选人懒加载）
  - `engine/delegate/`：`ProcessCcDelegate`（`ccNode` 自动抄送节点内部 Flowable `JavaDelegate`，Bean 名 `processCcDelegate`，不加入普通 ServiceTask 白名单）
  - `engine/gateway/`：独立于 `form` 域的网关条件引擎（`ConditionCompareSupport` + `ConditionOperatorRegistry` 11 种互逆运算符 + `ConditionValueResolver` 支持 `fieldId` 与复合字段子维度 `fieldId.subKey` 取值 + `GatewayConditionValidator` + `GatewayConditionEngine` + `GatewayConditionEvaluator`；绑定全局表单时对 `FORM_FIELD` 节点经由 `DynamicFormService` 委托字段处理器执行校验与比较，支持 `UNDER_ORG` / `NOT_UNDER_ORG` / `CONTAINS_ALL`）
  - `engine/back/`：`BackEngine`、`BackReturnStackManager`、`BackGatewayGuardSupport`（支持 `prev`/`specific`/`choose`、不可逆节点截断与白名单、`normal`/`direct_return`/`choose_on_back` 栈式直返与网关防绕过降级、会签 `re_approve_all`/`skip_approved` 重审粒度、并行 `collapse_all`/`current_branch_only`/`forbid_in_parallel` 退回粒度及 `auto`/`last_handler`/`reassign` 办理人策略，退回时同步清理 `chooseUnion_*` 累选变量）
  - `engine/guard/`：`ProcessGuard`（凭 `taskId` 反查并绑定活跃实例，杜绝跨实例越权，并拦截 `PENDING` 委派态与临时加签链非法动作）
  - `engine/recorder/`：`HandleInfoRecorder`（单一写入入口 + Jackson `extra` 序列化）、`ProcessCcRecorder`（`cat_process_cc` 批量 Upsert 与标准化轨迹 `extra` 构造）
  - `engine/hook/`：`ProcessLifecycleHook`（恒定 3 方法：`supports()` / `before()` / `after()`）、`ProcessHookDispatcher`（按 `@Order` 与 `supports()` 精准分发）、`ProcessHookContext` 及示例 `LoggingProcessLifecycleHook`
  - `engine/listener/`：`ApprovalTaskCreateListener`（`autoApproveIfSelf` 事务提交后经 `AutoPassTaskHandler` 以 `REQUIRES_NEW` 独立事务自动通过）、`NodeRoundEventListener`、`ProcessInstanceEndListener`
  - `engine/action/`：`ProcessActionHandler`、`AbstractTaskActionHandler`（统一任务动作 5 步模板）、`ProcessActionDispatcher`（按 DTO 类型自动路由）及 `handler/` 下 11 个独立无状态处理器（`Start` / `Claim` / `Pass` / `Reject` / `Back` / `Transfer` / `Delegate` / `ResolveDelegate` / `Copy` / `AddSign` / `AutoPass`）

## 数据表映射

| 表名 | 实体 | 说明 |
|---|---|---|
| `cat_process_definition` | `ProcessDefinitionDO` | 流程定义主表（含逻辑删除 `deleted`） |
| `cat_process_definition_version` | `ProcessDefinitionVersionDO` | 流程定义版本轻量元数据表（`version_num` 排序、`flowable_deployment_id` / `flowable_proc_def_id` 引擎映射、`publish_remark` 发布说明；列表/历史/删除判定仅查此表） |
| `cat_process_definition_content` | `ProcessDefinitionContentDO` | 流程定义版本大字段内容表（与版本表 1:1 共享主键 `version_id`，隔离 `raw_data` 与 BPMN `xml` 大字段，仅详情/发布/复制时按主键回表） |
| `cat_process_definition_form` | `ProcessDefinitionFormDO` | 流程定义与动态表单绑定（`GLOBAL` / `NODE`） |
| `cat_process_node_field_permission` | `ProcessNodeFieldPermissionDO` | 节点级表单字段权限（`VISIBLE`/`READONLY`/`HIDDEN`/`REQUIRED`） |
| `cat_process_gateway_condition` | `ProcessGatewayConditionDO` | 排他/包容网关连线条件（`NATIVE` / `CUSTOM` / 默认走向） |
| `cat_process_gateway_condition_node` | `ProcessGatewayConditionNodeDO` | `CUSTOM` 模式嵌套规则树节点（纯 Jackson 动态值 TypeHandler） |
| `cat_process_instance` | `ProcessInstanceDO` | 流程实例业务主表（含逻辑删除 `deleted`） |
| `cat_process_instance_form` | `ProcessInstanceFormDO` | 流程实例与动态表单实例关联表 |
| `cat_process_handle_info` | `ProcessHandleInfoDO` | 流程处理历史记录表（含节点轮次 `round` 与 JSON `extra`，同时承载 `handle_type = 'copy'` 完整抄送轨迹） |
| `cat_process_cc` | `ProcessCcDO` | 流程抄送收件箱表（`(process_instance_id, cc_user_id)` 唯一，再次抄送原地刷新最新摘要、累加 `cc_count` 并重置未读） |

> 此外，多视角待办/待认领分页与引擎运行态读写 Flowable `ACT_*` 表；`application-dev.yaml` 显式关闭 `flowable.database-schema-update=false` 与 `flowable.check-process-definitions=false`，表结构由手工 DDL 显式演进。

## 缓存 Key 与配置项

- **Redis Key**：`process:code:seq:{yyyyMMdd}`（`ProcessConstants.PROCESS_CODE_SEQ`，TTL **48 小时**，单号格式 `JB-yyyyMMdd-0001`）。
- **Flowable 配置**（[application-dev.yaml](../../../../../../resources/config/application-dev.yaml) / [application-test.yaml](../../../../../../../test/resources/config/application-test.yaml)）：
  - 开发环境：`flowable.database-schema-update: false`、`check-process-definitions: false`、`history-level: audit`、`async-executor-activate: true`。
  - 离线测试环境：`flowable.process.enabled: false`、`async-executor-activate: false`。

## 跨域边界与核心约束

1. **严格域间解耦**：
   - 动态表单全部经由 `DynamicFormService` 读写、校验、发起态动态默认值解析（`info(..., true)`）及网关表单字段条件求值，严禁直连 `form` 域 Mapper；
   - 用户昵称与选人策略组求值全部经由 `UserService`（`selectorInitByIds` / `getDisplayNamesByIds` / `mapActiveUserIdsByRoleIds` / `mapActiveUserIdsByOrgIds`）与 `OrgService`（`listSubTreeOrgIds` / `mapSubTreeOrgIds`），严禁 `INNER JOIN cat_user` 或直连 `UserMapper`。
2. **操作类入参统一规范**：
   - 运行态任务操作抽象基类 `ProcessTaskActionDTO(taskId, remark)`，所有动作各自定义独立具名子类（`ProcessTaskClaimDTO` / `ProcessTaskRejectDTO` / `ProcessTaskPassDTO` / `ProcessTaskBackDTO`），Controller 严禁裸用基类；
   - 任务操作不再接收冗余的 `processInstanceId`，统一由服务端凭 `taskId` 校验权限并反查绑定所属实例。
3. **鉴权红线**：
   - 前台列表、角标与可发起定义列表（`/processInstance/application/*`、`/processInstance/approval/donePage`、`/processInstance/approval/ccPage`、`/processInstance/approval/ccReadAll`、`/processTask/application/page`、`/processTask/approval/*`、`/processDefinition/deployList`）强制必传 `processCategory`，经 `ProcessCategoryEnum.require` 校验合法后通过 `PermissionService.hasCode("process:application:" + code)` / `hasCode("process:approval:" + code)`（零 SQL 缓存）做分类权限隔离；`startInfo` / `startCopyCandidates` / `saveDraft` / `start` 按目标流程定义分类校验申请权，无权一律返回 `403`；
   - `GET /processInstance/info` 保持 **100% 纯只读**，仅允许发起人、当前待办/候选人、历史参与人、被抄送人（`cat_process_cc`）或管理员访问，其余一律返回 `403`；抄送已读状态仅通过 `POST /processInstance/approval/ccRead` / `ccReadAll` 显式更新；
   - `POST /processInstance/approval/donePage`（我已办）严格按当前用户 `handle_user` 过滤并排除 `handle_type IN ('copy', 'add_sign')`、按最后办结时间倒序，返回 `lastHandleTime`；`to_claim` 通过 `ACT_RU_IDENTITYLINK` semi-join 命中用户索引并防多候选重复。
