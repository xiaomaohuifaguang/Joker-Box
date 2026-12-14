# website 业务域（网站收藏）

提供常用网站导航书签的分页管理、分组聚合展示与增删改查能力。

## 涉及数据表与路由

- **主表**：`cat_website`（实体：`WebsiteDO`，自增整数主键 `id`，物理删除，无逻辑删除列）
- **路由前缀**：`/website`（6 个接口：`POST /queryPage`、`GET /group`、`POST /add`、`POST /update`、`POST /delete`、`GET /info`）
- **Knife4j 分组**：`13-网站收藏`

## 域内业务约定

- **默认分组兜底**：新增、修改或分组聚合时，若 `groupName` 为空或纯空白，统一规范为 `"默认"`。
- **条件分页检索**：`POST /website/queryPage` 支持 `groupName` 精确筛选与 `search` 对 `title` / `description` / `url` 的模糊匹配，按 `id DESC` 排序。
- **分组展示顺序**：`GET /website/group` 按 `id ASC` 查询并保持分组首次出现顺序聚合为 `WebsiteGroupVO(groupName, child)`。
