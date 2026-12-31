# form（动态表单域）

负责动态表单设计、多版本发布/停用快照管理、嵌套字段联动规则评估、19 种基础字段 + 可扩展 `CUSTOM` 自定义组件字段（内置 `ORG_SELECTOR` / `USER_SELECTOR` / `ORG_USER_SELECTOR` 及参考模板 `DEMO_COMPANY_CARD` / `DEMO_PURCHASE_ITEMS`）校验与比较、动态默认值解析、展示值批量水合、表单实例存储及字段/分组复用模板库管理，并向流程域提供只读/写入及条件比较服务边界。

## 涉及数据表与路由

| 数据表 | 说明 |
|---|---|
| `cat_dynamic_form` | 动态表单主表（`version = DRAFT / 数字版本`，`status = 0 草稿 / 1 发布 / -1 停用`，`@TableLogic`） |
| `cat_dynamic_form_field_group` | 表单字段分组快照表（按 `form_id + version` 隔离） |
| `cat_dynamic_form_field` | 表单字段定义快照表（含 `custom_type` 二级自定义组件编码列；5 个 JSON/动态列统一由 Jackson TypeHandler 编解码） |
| `cat_dynamic_form_linkage_rule` | 联动规则快照表 |
| `cat_dynamic_form_linkage_node` | 联动条件树节点表（`AND` / `OR` / `CONDITION`） |
| `cat_dynamic_form_publish_history` | 发布历史记录表 |
| `cat_dynamic_form_instance` | 表单实例主表（`form_data` 存 JSON Map 快照） |
| `cat_dynamic_form_field_instance` | 表单字段实例值表 |
| `cat_dynamic_form_field_template` | 复用字段模板库 |
| `cat_dynamic_form_field__group_template` | 复用字段分组模板库（保留历史双下划线表名） |

- **路由前缀**：`/dynamicForm`、`/dynamicFormFieldTemplate`、`/dynamicFormFieldGroupTemplate`（Knife4j 分组：`11-动态表单`）。
- **XML 位置**：`src/main/resources/mapper/form/*.xml`。

## 缓存 Key 清单（自动拼接 `joker-box:` 前缀）

| 常量 | Key 模板 | 结构 | TTL | 清理时机 |
|---|---|---|---|---|
| `FormConstants.PUBLISHED_FORM_SCHEMA` | `form:schema:{formId}:{version}` | String (JSON，已发布不可变版本分组/字段/联动树快照) | 1 小时 | `deploy` 事务提交后清理（防发布前空值短缓存残留） |

## 核心架构与业务约束

- **零 Fastjson2**：全部 JSON/动态列使用 `mapper/handler/` 下 6 个 Jackson TypeHandler，兼容历史字符串原样落库与双引号脏数据。
- **多态字段处理器体系（`field/`）**：所有 19 种基础字段（`field/basic/`）与 `CUSTOM` 自定义组件（`field/custom/`，继承 `AbstractCustomFieldHandler`）统一继承 `AbstractFormFieldHandler<P, V>`，由 `FormFieldRegistry` 按 `(type, customType)` 二级路由管理，收口元数据描述符（`GET /dynamicForm/fieldTypes`，含 `ComparableDimension.options` 枚举候选项）、配置与运行时校验、值标准化清洗、复合字段子维度比较（`fieldId.subKey` + `UNDER_ORG` / `NOT_UNDER_ORG` / `CONTAINS_ALL`）、动态默认值解析（`GET /dynamicForm/info?resolveDefault=true`）、批量水合回显（`displayValue` / `displaySummary`，未注册 `customType` 自动提取兜底摘要不抛错）及通用动作通道（`POST /dynamicForm/custom/action`）。
- **职责拆分**：联动规则评估（`LinkageEngine`）、发布前 7 步 Schema 校验（`FormSchemaValidator`，含同源 API 防 SSRF 与日期/区间默认值校验）、填报数据校验（`FormDataValidator`，跨字段全量收集错误并抛出 `FormValidationException`，由局部 `FormExceptionHandler` 返回 HTTP 400 + `data.fieldErrors`）均委托 `FormFieldRegistry` 执行字段级规则。
- **行级权限**：表单修改、删除（仅草稿态）、发布、停用均要求 **创建人本人或管理员**（否则返回 `403`）。
- **跨域解耦**：表单分页创建人昵称与组织/人员字段通过 `UserService` / `OrgService` 协作；`process` 流程域仅通过 `DynamicFormService` 消费表单版本、实例读写及字段条件比较/校验能力，严禁直连 `form` 私有 Mapper。
