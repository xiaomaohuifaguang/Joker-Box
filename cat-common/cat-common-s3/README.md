# cat-common-s3

基于 AWS SDK v2 的对象存储 Starter，兼容 MinIO 与标准 S3 协议，支持流式上传、分片 Range 下载与对象删除。

## 核心组件

| 类 | 说明 |
|---|---|
| `S3Service` | 统一对象存储接口（上传、下载、Range 流式读取、存在性检查、删除等） |
| `impl.AwsS3Service` | 基于 `S3Client` 的实现 |
| `config.S3AutoConfiguration` | 条件装配 `S3Client` 与 `S3Service`（`cat.s3.enabled=true`，`matchIfMissing=true`） |
| `config.S3Properties` | 配置绑定类（前缀 `cat.s3`） |

## 配置项（`cat.s3`）

| 属性 | 默认值 | 说明 |
|---|---|---|
| `enabled` | `true` | 是否启用 S3 自动装配（测试切片可设为 `false` 关闭） |
| `endpoint` | 无（必填） | 对象存储访问地址（如 MinIO 地址） |
| `access-key` / `secret-key` | 无（必填） | 访问凭证（生产通过环境变量注入） |
| `bucket-name` | 无（必填） | 默认存储桶名称 |
| `region` | `us-east-1` | 区域标识 |
| `path-style-access` | `true` | Path-Style 访问模式（MinIO 需保持 `true`） |

## 使用注意

- `S3AutoConfiguration` 采用 `matchIfMissing = true` 并在创建 `S3Client` 时校验 `endpoint` 非空，既避免多 profile 下 IDE 误报 Bean 缺失，又保证缺配置时快速失败。
- 删除数据库文件记录对应的远端对象时，应放在 `TransactionUtils.afterCommit(...)` 中执行。
