package com.cat.common.opensearch.spi;

import org.opensearch.client.opensearch.indices.CreateIndexRequest;

/**
 * OpenSearch 索引定义 SPI。
 * <p>
 * 各业务域实现本接口并注册为 Spring Bean 后，{@code OpenSearchIndexInitializer} 会在应用启动时检查索引是否存在并自动创建。
 * 索引名建议通过 {@link com.cat.common.opensearch.OpenSearchService#makeIndexName(String)} 统一拼接前缀。
 * <p>
 * 注意：业务侧通过 {@code @Component} 注册实现类时，应配合
 * {@code @ConditionalOnProperty(prefix = "cat.opensearch", name = "enabled", havingValue = "true", matchIfMissing = true)}
 * 而<b>不要</b>使用 {@code @ConditionalOnBean(OpenSearchService.class)}，因为组件扫描早于 {@code @AutoConfiguration} 解析，
 * 会导致条件恒为 false 而漏注册。
 */
@FunctionalInterface
public interface IndexConfigurable {

    /**
     * 构建索引创建请求（包含完整索引名、settings 与 mappings）
     *
     * @return 索引创建请求，不能为 null
     */
    CreateIndexRequest createIndexRequest();

}
