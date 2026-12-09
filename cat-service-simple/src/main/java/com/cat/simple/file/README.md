# file（文件与头像存储域）

基于 `cat-common-s3` 封装普通业务文件与用户头像的上传、元数据记录、流式 Range 下载及删除。

## 涉及数据表与路由

- **数据表**：`cat_file_info`（主键 `id` 与 `parent_id` 为 UUID `varchar`）
- **路由前缀**：`/file`（Knife4j 分组：`04-文件管理`）；头像接口由 `/auth/avatarUpload` 与 `/auth/avatar` 透传调用 `FileService`

## 配置项（`cat.file`）

- `max-normal-user-size-bytes`：普通用户单文件大小上限（默认 `100 MB`）
- `max-avatar-size-bytes`：头像单文件大小上限（默认 `10 MB`）
- `local-tmp-dir`：可选本地临时目录

## 关键约束

- **流式上传与孤儿清理**：采用同步流式上传至 S3，数据库落表失败时主动清理已上传对象，防止产生孤儿文件。
- **删除顺序**：删除文件时先删数据库记录，再在 `TransactionUtils.afterCommit(...)` 中按 `userId` 维度定位并删除 S3 对象。
- **Range 与 404 约定**：下载支持 HTTP Range（`206` / `416`）；`FileInfoVO.size` 为基本类型 `long`（输出 JSON 数字）；文件或头像不存在时直接返回 HTTP `404` + `HttpResult` JSON，不返回服务端兜底 `404.png`。
