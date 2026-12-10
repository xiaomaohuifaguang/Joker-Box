package com.cat.common.opensearch.config;

import com.cat.common.opensearch.OpenSearchService;
import com.cat.common.opensearch.impl.DefaultOpenSearchService;
import com.cat.common.opensearch.initializer.OpenSearchIndexInitializer;
import com.cat.common.opensearch.spi.IndexConfigurable;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateDeserializer;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateSerializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalTimeSerializer;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.auth.AuthScope;
import org.apache.hc.client5.http.auth.UsernamePasswordCredentials;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.auth.BasicCredentialsProvider;
import org.apache.hc.client5.http.impl.nio.PoolingAsyncClientConnectionManager;
import org.apache.hc.client5.http.impl.nio.PoolingAsyncClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.ClientTlsStrategyBuilder;
import org.apache.hc.client5.http.ssl.NoopHostnameVerifier;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.nio.ssl.TlsStrategy;
import org.apache.hc.core5.ssl.SSLContextBuilder;
import org.apache.hc.core5.util.Timeout;
import org.opensearch.client.json.jackson.JacksonJsonpMapper;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.transport.OpenSearchTransport;
import org.opensearch.client.transport.httpclient5.ApacheHttpClient5TransportBuilder;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;

import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenSearch 自动配置。
 * <p>
 * 默认启用（{@code cat.opensearch.enabled=true}，{@code matchIfMissing=true}）；
 * 离线测试或未启用检索能力的环境可通过配置 {@code cat.opensearch.enabled=false} 完全关闭。
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(OpenSearchClient.class)
@EnableConfigurationProperties(OpenSearchProperties.class)
@ConditionalOnProperty(prefix = "cat.opensearch", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OpenSearchAutoConfiguration {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");

    /**
     * 装配 {@link OpenSearchClient}（底层使用 HTTP5 Transport，不直接将 {@code ApacheHttpClient5Transport} 暴露为 Bean，
     * 避免 Spring 反射扫描其可选 Reactor 方法签名在无 {@code reactor-core} 依赖的服务中触发 {@code NoClassDefFoundError}）
     */
    @Bean
    @ConditionalOnMissingBean
    public OpenSearchClient openSearchClient(OpenSearchProperties properties) {
        OpenSearchTransport transport = buildTransport(properties);
        return new OpenSearchClient(transport);
    }

    /**
     * 在 Spring 容器销毁时自动关闭 {@link OpenSearchClient} 底层 HTTP5 连接池
     */
    @Bean
    @ConditionalOnMissingBean(name = "openSearchTransportShutdownHook")
    public DisposableBean openSearchTransportShutdownHook(OpenSearchClient openSearchClient) {
        return () -> {
            OpenSearchTransport transport = openSearchClient._transport();
            if (transport != null) {
                transport.close();
            }
        };
    }

    private OpenSearchTransport buildTransport(OpenSearchProperties properties) {
        HttpHost[] hosts = resolveHttpHosts(properties);
        Timeout connectTimeout = Timeout.ofMilliseconds(Math.max(100L, properties.getConnectTimeout().toMillis()));
        Timeout socketTimeout = Timeout.ofMilliseconds(Math.max(100L, properties.getSocketTimeout().toMillis()));

        ConnectionConfig connectionConfig = ConnectionConfig.custom()
                .setConnectTimeout(connectTimeout)
                .setSocketTimeout(socketTimeout)
                .build();

        PoolingAsyncClientConnectionManagerBuilder cmBuilder = PoolingAsyncClientConnectionManagerBuilder.create()
                .setDefaultConnectionConfig(connectionConfig);

        if (properties.isInsecureSkipTlsVerify()) {
            log.warn("[OpenSearch] 已开启 insecureSkipTlsVerify=true（跳过 HTTPS 证书与主机名校验），仅限开发环境使用！");
            cmBuilder.setTlsStrategy(buildInsecureTlsStrategy());
        }
        PoolingAsyncClientConnectionManager connectionManager = cmBuilder.build();

        RequestConfig requestConfig = RequestConfig.custom()
                .setResponseTimeout(socketTimeout)
                .build();

        BasicCredentialsProvider credentialsProvider = buildCredentialsProvider(properties, hosts);

        return ApacheHttpClient5TransportBuilder.builder(hosts)
                .setMapper(new JacksonJsonpMapper(createOpenSearchObjectMapper()))
                .setHttpClientConfigCallback(httpClientBuilder -> {
                    httpClientBuilder
                            .setConnectionManager(connectionManager)
                            .setDefaultRequestConfig(requestConfig);
                    if (credentialsProvider != null) {
                        httpClientBuilder.setDefaultCredentialsProvider(credentialsProvider);
                    }
                    return httpClientBuilder;
                })
                .build();
    }

    @Bean
    @ConditionalOnMissingBean(OpenSearchService.class)
    public OpenSearchService openSearchService(OpenSearchClient openSearchClient, OpenSearchProperties properties) {
        return new DefaultOpenSearchService(openSearchClient, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "cat.opensearch", name = "init-indices-on-startup", havingValue = "true", matchIfMissing = true)
    public OpenSearchIndexInitializer openSearchIndexInitializer(OpenSearchClient openSearchClient,
                                                                 ObjectProvider<IndexConfigurable> indexConfigurables) {
        return new OpenSearchIndexInitializer(openSearchClient, indexConfigurables);
    }

    /**
     * 解析 OpenSearch 目标节点列表（优先使用 {@code uris}，否则回退至 {@code scheme/host/port}）
     */
    static HttpHost[] resolveHttpHosts(OpenSearchProperties properties) {
        List<String> uris = properties.getUris();
        if (uris != null && !uris.isEmpty()) {
            List<HttpHost> hosts = new ArrayList<>(uris.size());
            for (String rawUri : uris) {
                if (!StringUtils.hasText(rawUri)) {
                    continue;
                }
                URI uri = URI.create(rawUri.trim());
                if (!StringUtils.hasText(uri.getScheme()) || !StringUtils.hasText(uri.getHost())) {
                    throw new IllegalStateException("cat.opensearch.uris 包含非法地址: " + rawUri);
                }
                int port = uri.getPort() > 0 ? uri.getPort() : ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80);
                hosts.add(new HttpHost(uri.getScheme(), uri.getHost(), port));
            }
            if (hosts.isEmpty()) {
                throw new IllegalStateException("cat.opensearch.uris 不能为空白项，请检查配置或设置 cat.opensearch.enabled=false");
            }
            return hosts.toArray(new HttpHost[0]);
        }

        if (!StringUtils.hasText(properties.getHost())) {
            throw new IllegalStateException("cat.opensearch.host 不能为空，请检查配置或设置 cat.opensearch.enabled=false");
        }
        String scheme = StringUtils.hasText(properties.getScheme()) ? properties.getScheme().trim() : "https";
        return new HttpHost[]{new HttpHost(scheme, properties.getHost().trim(), properties.getPort())};
    }

    /**
     * 构建 OpenSearch 专用 Jackson ObjectMapper：
     * <ul>
     *   <li>仅序列化非空字段、忽略未知属性、禁用时间戳数组；</li>
     *   <li>统一按 {@code yyyy-MM-dd HH:mm:ss} 输出 {@link LocalDateTime}，反序列化兼容空格格式、ISO-8601 与毫秒时间戳。</li>
     * </ul>
     */
    static ObjectMapper createOpenSearchObjectMapper() {
        ObjectMapper om = new ObjectMapper();
        om.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        om.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        om.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

        JavaTimeModule timeModule = new JavaTimeModule();
        timeModule.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(DATE_TIME_FORMATTER));
        timeModule.addDeserializer(LocalDateTime.class, new TolerantLocalDateTimeDeserializer());
        timeModule.addSerializer(LocalDate.class, new LocalDateSerializer(DATE_FORMATTER));
        timeModule.addDeserializer(LocalDate.class, new LocalDateDeserializer(DATE_FORMATTER));
        timeModule.addSerializer(LocalTime.class, new LocalTimeSerializer(TIME_FORMATTER));
        timeModule.addDeserializer(LocalTime.class, new LocalTimeDeserializer(TIME_FORMATTER));
        om.registerModule(timeModule);
        return om;
    }

    private BasicCredentialsProvider buildCredentialsProvider(OpenSearchProperties properties, HttpHost[] hosts) {
        if (!StringUtils.hasText(properties.getUsername())) {
            return null;
        }
        char[] passwordChars = properties.getPassword() != null ? properties.getPassword().toCharArray() : new char[0];
        UsernamePasswordCredentials credentials = new UsernamePasswordCredentials(properties.getUsername(), passwordChars);
        BasicCredentialsProvider provider = new BasicCredentialsProvider();
        for (HttpHost host : hosts) {
            provider.setCredentials(new AuthScope(host), credentials);
        }
        return provider;
    }

    private TlsStrategy buildInsecureTlsStrategy() {
        try {
            SSLContext sslContext = SSLContextBuilder.create()
                    .loadTrustMaterial(null, (chains, authType) -> true)
                    .build();
            return ClientTlsStrategyBuilder.create()
                    .setSslContext(sslContext)
                    .setHostnameVerifier(NoopHostnameVerifier.INSTANCE)
                    .build();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("初始化 OpenSearch 信任所有证书 TLS 策略失败", e);
        }
    }

    /**
     * 兼容多格式反序列化 {@link LocalDateTime}（适配历史 ISO-8601、标准空格格式及 epoch_millis）
     */
    private static final class TolerantLocalDateTimeDeserializer extends JsonDeserializer<LocalDateTime> {

        @Override
        public LocalDateTime deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
            if (p.currentToken().isNumeric()) {
                return LocalDateTime.ofInstant(Instant.ofEpochMilli(p.getLongValue()), ZoneId.systemDefault());
            }
            String text = p.getText();
            if (!StringUtils.hasText(text)) {
                return null;
            }
            String trimmed = text.trim();
            if (trimmed.contains("T")) {
                return LocalDateTime.parse(trimmed, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            }
            return LocalDateTime.parse(trimmed, DATE_TIME_FORMATTER);
        }

    }

}
