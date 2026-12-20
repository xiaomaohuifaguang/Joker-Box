# Joker-Box

Joker-Box 后端多模块服务仓库，基于 **Java 21 + Spring Boot 3.5 + MyBatis-Plus + Redisson + Knife4j OpenAPI 3.1** 构建，按「可复用基础设施（`cat-common`）+ 同级业务服务（`cat-service-*`）」双层架构演进。

## 仓库结构

```text
joker-box/
├── pom.xml                      # 根 POM（依赖版本统一托管、编译器注解处理器、Surefire 配置）
├── docs/开发规范/                # 全局架构与开发策略规范（见 docs/开发规范/README.md）
├── cat-common/                  # 公共基础设施 Starter 聚合层（见 cat-common/README.md）
│   ├── cat-common-core          # 核心异常、HttpResult、分页与通用视图模型
│   ├── cat-common-mybatis-plus  # 分页/防全表插件、字段自动填充与事务回调工具
│   ├── cat-common-cache         # Redis 缓存抽象、前缀隔离、防击穿/穿透/雪崩与熔断
│   ├── cat-common-s3            # S3 / MinIO 对象存储封装
│   ├── cat-common-opensearch    # OpenSearch 客户端、分页检索与索引初始化 SPI
│   ├── cat-common-rocketmq      # RocketMQ 发送封装、链路透传与消费者基类
│   ├── cat-common-schedule      # 定时任务多线程调度、TraceId 注入与 ShedLock 分布式锁
│   ├── cat-common-web           # 全局异常、CORS、TraceId 链路追踪与 Jackson 序列化
│   ├── cat-common-doc           # OpenAPI 3.1 / Knife4j 文档与 Schema 对齐
│   ├── cat-common-security      # 无状态认证与动态路径授权 SPI 底座
│   ├── cat-common-ratelimit     # 分布式限流底座（Redis Lua + 本地降级、注解/YAML/编程式）
│   ├── cat-common-nacos-discovery # Nacos 服务注册发现、LoadBalancer 与实例元数据增强
│   ├── cat-common-nacos-config  # Nacos 动态配置中心、离线兜底与安全刷新审计
│   └── cat-common-rpc           # OpenFeign + 负载均衡 RestClient、链路/鉴权透传与异常解码
└── cat-service-simple/          # 核心综合业务服务（见 cat-service-simple/README.md）
```

## 快速开始

1. **环境要求**：JDK 21、Maven 3.9+。
2. **离线编译与单元测试**（无需连接数据库/Redis/S3）：
   ```bash
   mvn clean test
   ```
3. **打包**：
   ```bash
   mvn clean package
   ```
4. **本地启动**：复制目标服务目录下的 `.env.example` 为 `.env`（如 `cat-service-simple/.env`，已被 `.gitignore` 忽略）并填写本机连接配置，在 IDEA 中运行对应服务的启动类（如 `CatSimpleApplication`，默认激活 `dev` profile）；接口文档地址为 `http://localhost:<port>/<context-path>/doc.html`。

## 文档入口

- [全局开发策略与规范（含新服务/新域 Checklist）](./docs/开发规范/README.md)
- [公共基础设施总览（`cat-common`）](./cat-common/README.md)
- [核心综合服务说明（`cat-service-simple`）](./cat-service-simple/README.md)
