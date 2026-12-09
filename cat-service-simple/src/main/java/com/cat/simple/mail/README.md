# mail（邮件发送与记录域）

负责邮箱验证码生成/校验/防刷冷却、FreeMarker 邮件模板渲染、异步 SMTP 发送及发送记录分页查询。

## 涉及数据表、路由与模板

- **数据表**：`cat_mail_info`（Mapper XML：`mapper/mail/MailInfoMapper.xml`）
- **路由前缀**：`/mailInfo`（Knife4j 分组：`03-邮件管理`）
- **邮件模板**：`src/main/resources/templates/mail/code.ftl`、`notification.ftl`

## 配置项（`cat.mail`）与缓存 Key

- **配置属性**（`MailProperties`）：`from-name`（默认 `Joker-Box`）、`code-expire-seconds`（默认 300s）、`code-cooldown-seconds`（默认 60s）、`code-length`（默认 6 位 `SecureRandom` 数字码）。
- **缓存 Key**：
  - `MailConstants.MAIL_CODE`（`mail:code:{mail}`，String，TTL 5 分钟）
  - `MailConstants.MAIL_CODE_COOLDOWN`（`mail:code:cooldown:{mail}`，String，TTL 60 秒）

## 关键约束

- 同步完成模板渲染与发送记录入库，SMTP 发送异步提交至 `ThreadPoolConfig.MAIL_EXECUTOR`。
- `MailServiceImpl` 通过 `ObjectProvider<JavaMailSender>` 注入发信器，避免未配 `spring.mail.host` 时启动失败或 IDE 报错。
- 生产与开发环境必须在 `spring.mail.properties.mail.smtp` 配置 `connectiontimeout` / `timeout` / `writetimeout`。
