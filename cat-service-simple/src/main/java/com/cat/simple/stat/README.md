# stat（统计中心域）

负责平台运营看板的只读统计聚合，包括用户总量/今日新增、近 N 天每日注册趋势折线图与接口调用频次 Top N 排行。

## 涉及数据表与路由

- **只读聚合表**：`cat_user`、`cat_api_path`、`cat_web_log`（Mapper XML 位于 `resources/mapper/stat/StatisticalCenterMapper.xml`，零写操作、零 DDL 变更）
- **路由前缀**：`/statisticalCenter`（Knife4j 分组：`09-统计中心`，全部只读接口统一采用 `GET`）

## 关键设计

- **强类型模型**：以 `StatBucket`、`PeopleCountVO`、`ChartDataVO` 替代历史裸 `HashMap<String, Object>`；数值指标均采用原始类型 `long` / `long[]`，避免全局 `Long -> String` Jackson 序列化规则把图表数值转成字符串。
- **日期补齐**：`peopleCreateByDay` 按自然日连续生成 `[today - days + 1, today]` 序列，无注册记录的日期自动补 `0`。
