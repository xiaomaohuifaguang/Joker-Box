# form（动态表单域）

负责动态表单设计、多版本发布/停用快照管理、嵌套字段联动规则评估、19 种字段类型填报校验、表单实例存储及字段/分组复用模板库管理，并向流程域提供只读/写入服务边界。

## 涉及数据表与路由（零 DDL 兼容）

| 数据表 | 说明 |
|---|---|
| `cat_dynamic_form` | 动态表单主表（`version = DRAFT / 数字版本`，`status = 0 草稿 / 1 发布 / -1 停用`，`@TableLogic`） |
| `cat_dynamic_form_field_group` | 表单字段分组快照表（按 `form_id + version` 隔离） |
| `cat_dynamic_form_field` | 表单字段定义快照表（5 个 JSON/动态列统一由 Jackson TypeHandler 编解码） |
| `cat_dynamic_form_linkage_rule` | 联动规则快照表 |
| `cat_dynamic_form_linkage_node` | 联动条件树节点表（`AND` / `OR` / `CONDITION`） |
| `cat_dynamic_form_publish_history` | 发布历史记录表 |
| `cat_dynamic_form_instance` | 表单实例主表（`form_data` 存 JSON Map 快照） |
| `cat_dynamic_form_field_instance` | 表单字段实例值表 |
| `cat_dynamic_form_field_template` | 复用字段模板库 |
| `cat_dynamic_form_field__group_template` | 复用字段分组模板库（保留历史双下划线表名） |

- **路由前缀**：`/dynamicForm`、`/dynamicFormFieldTemplate`、`/dynamicFormFieldGroupTemplate`（Knife4j 分组：`11-动态表单`）。
- **XML 位置**：`src/main/resources/mapper/form/*.xml`。

## 核心架构与业务约束

- **零 Fastjson2**：全部 JSON/动态列使用 `mapper/handler/` 下 6 个 Jackson TypeHandler，兼容历史字符串原样落库与双引号脏数据。
- **职责拆分**：联动规则评估（`LinkageEngine`）、发布前 7 步 Schema 校验（`FormSchemaValidator`，含同源 API 防 SSRF）、填报数据校验（`FormDataValidator`）均独立成无状态组件。
- **行级权限**：表单修改、删除（仅草稿态）、发布、停用均要求 **创建人本人或管理员**（否则返回 `403`）。
- **跨域解耦**：表单分页创建人昵称通过 `UserService.selectorInitByIds` 批量回填；后续 `process` 流程域仅通过 `DynamicFormService` 消费表单版本与实例能力，严禁直连 `form` 私有 Mapper。
