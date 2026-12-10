package com.cat.common.opensearch.spi;

import org.opensearch.client.opensearch.indices.CreateIndexRequest;

/**
 * OpenSearch 索引定义 SPI。
 * <p>
 * 各业务域实现本接口并注册为 Spring Bean 后，{@code OpenSearchIndexInitializer} 会在应用启动时检查索引是否存在并自动创建。
 * 索引名建议通过 {@link com.cat.common.opensearch.OpenSearchService#makeIndexName(String)} 统一拼接前缀。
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
