package com.cat.simple.gandashi.opensearch;

import com.cat.common.opensearch.OpenSearchService;
import com.cat.common.opensearch.spi.IndexConfigurable;
import com.cat.simple.gandashi.constant.GanDaShiConstants;
import lombok.RequiredArgsConstructor;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.indices.CreateIndexRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 干大事主贴 OpenSearch 索引定义（逻辑索引名 {@code gan_da_shi}，IK 分词 + 1024 维 KNN 向量）
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "cat.opensearch", name = "enabled", havingValue = "true", matchIfMissing = true)
public class GanDaShiIndexConfig implements IndexConfigurable {

    private final OpenSearchService openSearchService;

    @Override
    public CreateIndexRequest createIndexRequest() {
        return new CreateIndexRequest.Builder()
                .index(openSearchService.makeIndexName(GanDaShiConstants.POST_INDEX))
                .settings(s -> s
                        .numberOfShards(1)
                        .numberOfReplicas(1)
                        .knn(true)
                        .customSettings(Map.of(
                                "index.knn.derived_source.enabled", JsonData.of(false)
                        ))
                )
                .mappings(m -> m
                        .properties("id", p -> p.integer(i -> i))
                        .properties("title", p -> p.text(t -> t
                                .analyzer("ik_max_word")
                                .searchAnalyzer("ik_smart")
                                .fields("title_keyword", f -> f.keyword(k -> k.ignoreAbove(256)))
                        ))
                        .properties("content", p -> p.text(t -> t
                                .analyzer("ik_max_word")
                                .searchAnalyzer("ik_smart")
                        ))
                        .properties("text", p -> p.text(t -> t
                                .analyzer("ik_max_word")
                                .searchAnalyzer("ik_smart")
                        ))
                        .properties("digest", p -> p.text(t -> t
                                .analyzer("ik_max_word")
                                .searchAnalyzer("ik_smart")
                        ))
                        .properties("deleted", p -> p.keyword(k -> k))
                        .properties("createBy", p -> p.keyword(k -> k))
                        .properties("createTime", p -> p.date(d -> d
                                .format("yyyy-MM-dd HH:mm:ss||yyyy-MM-dd'T'HH:mm:ss.SSS||epoch_millis")
                        ))
                        .properties("viewCount", p -> p.integer(i -> i))
                        .properties("textEmbeddings", p -> p.knnVector(k -> k
                                .dimension(1024)
                                .spaceType("l2")
                                .mode("on_disk")
                        ))
                )
                .build();
    }

}
