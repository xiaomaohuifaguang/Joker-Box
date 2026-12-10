package com.cat.common.opensearch.initializer;

import com.cat.common.opensearch.spi.IndexConfigurable;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch.indices.CreateIndexRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * OpenSearch 启动索引初始化器。
 * <p>
 * 收集容器内全部 {@link IndexConfigurable} SPI 实现，逐一检查对应索引是否存在，不存在则自动创建。
 * 单个索引初始化失败仅记录错误日志并继续处理后续索引，避免中间件临时不可用阻断业务服务启动。
 */
@Slf4j
@RequiredArgsConstructor
public class OpenSearchIndexInitializer implements ApplicationRunner {

    private final OpenSearchClient openSearchClient;
    private final ObjectProvider<IndexConfigurable> indexConfigurables;

    @Override
    public void run(ApplicationArguments args) {
        List<IndexConfigurable> configs = indexConfigurables.orderedStream().toList();
        if (configs.isEmpty()) {
            log.info("[OpenSearch] 未发现任何 IndexConfigurable 实现，跳过启动索引初始化");
            return;
        }
        for (IndexConfigurable config : configs) {
            String index = "<unknown>";
            try {
                CreateIndexRequest request = config.createIndexRequest();
                if (request == null || !StringUtils.hasText(request.index())) {
                    log.warn("[OpenSearch] 跳过无效索引定义: {}", config.getClass().getName());
                    continue;
                }
                final String indexName = request.index();
                index = indexName;
                boolean exists = openSearchClient.indices().exists(e -> e.index(indexName)).value();
                if (!exists) {
                    openSearchClient.indices().create(request);
                    log.info("[OpenSearch] 索引 [{}] 创建成功", index);
                } else {
                    log.info("[OpenSearch] 索引 [{}] 已存在，跳过创建", index);
                }
            } catch (Exception e) {
                log.error("[OpenSearch] 索引 [{}] 初始化失败: {}", index, e.getMessage(), e);
            }
        }
    }

}
