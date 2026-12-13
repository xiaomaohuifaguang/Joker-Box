# ${domainPackage}（${tableComment}域）

负责${tableComment}（`cat` 表 `${tableName}`）的增删改查与分页管理。

## 涉及数据表与路由

- **数据表**：`${tableName}`（Mapper XML 位于 `resources/${mapperXmlDir}/${entityName}Mapper.xml`，<#if hasLogicDelete>启用 `@TableLogic` 逻辑删除<#else>物理删除</#if>）
- **路由前缀**：`${routePath}`（建议在 `application-dev.yaml` 的 `springdoc.group-configs` 中新增独立接口分组并登记至 `${serviceModule}/README.md`）

## 接口一览

| 方法 | 路径 | 说明 |
|---|---|---|
| `POST` | `${routePath}/add` | 新增${tableComment} |
| `POST` | `${routePath}/remove?${primaryKey.fieldName}=` | 删除${tableComment} |
| `POST` | `${routePath}/update` | 修改${tableComment} |
| `GET` | `${routePath}/info?${primaryKey.fieldName}=` | 查询${tableComment}详情 |
| `POST` | `${routePath}/queryPage` | 分页查询${tableComment} |
