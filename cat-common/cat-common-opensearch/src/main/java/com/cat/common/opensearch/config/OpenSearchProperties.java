package com.cat.common.opensearch.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenSearch 客户端与索引管理配置属性（前缀：{@code cat.opensearch}）
 */
@Data
@ConfigurationProperties(prefix = "cat.opensearch")
public class OpenSearchProperties {

    /**
     * 是否启用 OpenSearch 自动装配（离线单元测试或未部署 OpenSearch 的环境可设为 false）
     */
    private boolean enabled = true;

    /**
     * 单节点协议（http 或 https；当 {@link #uris} 非空时忽略此项）
     */
    private String scheme = "https";

    /**
     * 单节点主机地址（当 {@link #uris} 非空时忽略此项）
     */
    private String host = "localhost";

    /**
     * 单节点端口（当 {@link #uris} 非空时忽略此项）
     */
    private int port = 9200;

    /**
     * 多节点 URI 列表（例如 {@code https://10.0.0.1:9200}）；非空时优先于 {@code scheme/host/port}
     */
    private List<String> uris = new ArrayList<>();

    /**
     * Basic Auth 用户名（为空时不启用认证）
     */
    private String username;

    /**
     * Basic Auth 密码
     */
    private String password;

    /**
     * 索引名前缀（例如 {@code joker-box_dev_}，用于多环境或多服务共享集群时的命名空间隔离）
     */
    private String indexPrefix = "";

    /**
     * 是否跳过 HTTPS 证书与主机名校验（仅限使用自签名证书的本地/开发环境，生产环境严禁开启）
     */
    private boolean insecureSkipTlsVerify = false;

    /**
     * 建立连接超时时间（默认 5 秒）
     */
    private Duration connectTimeout = Duration.ofSeconds(5);

    /**
     * 请求读取/响应超时时间（默认 30 秒）
     */
    private Duration socketTimeout = Duration.ofSeconds(30);

    /**
     * 应用启动时是否自动执行所有 {@code IndexConfigurable} 初始化索引（默认 true）
     */
    private boolean initIndicesOnStartup = true;

}
