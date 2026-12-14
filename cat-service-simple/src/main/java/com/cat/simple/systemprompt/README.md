# systemprompt 业务域（系统提示）

负责全站系统公告/提示消息的后台维护与前台生效中提示查询。

## 涉及数据表与路由

- **主表**：`cat_system_prompt`（实体：`SystemPromptDO`，自增整数主键 `id`，逻辑删除 `deleted`，`create_by` 为原表 `varchar` 映射 `String`）
- **路由前缀**：`/systemPrompt`（6 个接口：`POST /add`、`POST /update`、`POST /remove`、`GET /info`、`POST /queryPage`、`GET /active`）
- **Knife4j 分组**：`14-系统提示`

## 跨域边界与业务约定

- **跨域解耦**：创建人名称（`createByName`）经由 `UserService.selectorInitByIds` 批量回填（零跨表 JOIN、零 N+1），对已删除用户或非数字账号安全兜底。
- **生效提示查询**：`GET /systemPrompt/active` 返回未删除且 `dead_time > now` 的有效提示，按 `create_time DESC, id DESC` 倒序排列（收口原 `SystemController#/system/prompt`）。
- **分页筛选**：`POST /systemPrompt/queryPage` 支持 `search`（按 `prompt` 模糊匹配）与 `activeOnly`（是否仅查生效中提示）。
