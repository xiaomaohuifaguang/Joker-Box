# codetable（数据字典域）

负责通用码表（字典类型）与码表项（平铺/树形字典值）的管理，以及高频下拉/级联选项缓存查询。

## 涉及数据表与路由

- **数据表**：`cat_code_table`、`cat_code_item`（主键均为 `ASSIGN_UUID` 字符串，逻辑删除字段 `deleted`）
- **路由前缀**：`/code-table`、`/code-item`（Knife4j 分组：`06-数据字典`）

## 缓存清单（`CodeTableConstants`）

| 常量 | Key 模板（由 `CacheService` 自动拼接 `${spring.application.name}:` 前缀） | 数据结构 | TTL | 说明 |
|---|---|---|---|---|
| `CODE_OPTIONS` | `codeTable:options:{code}` | JSON List | 6 小时 | 启用态码表选项列表（树形码表缓存级联树，不存在或停用时不写入缓存） |

## 关键约束

- **零 DDL 兼容**：严格兼容 `joker-box-dev` 的 `cat_code_table` / `cat_code_item` 表结构与字符串 UUID 主键。
- **树形防成环与级联删除**：
  - 非树形码表（`tree=0`）禁止为码表项设置 `parentId`；
  - 树形码表（`tree=1`）更新父级时严禁指向自身或子孙节点，且支持将 `parentId` 清空升为顶级节点；
  - 删除码表时级联逻辑删除其下全部码表项；删除树形码表项时级联逻辑删除其全部子孙项。
- **跨表保护**：更新码表项时禁止修改所属 `tableId`，避免树形关系孤立。
- **事务提交后清缓存**：码表与码表项的增删改均在 `TransactionUtils.afterCommit(...)` 内清理对应 `CODE_OPTIONS` 缓存（修改码表编码时同步清理新旧两个编码）。
