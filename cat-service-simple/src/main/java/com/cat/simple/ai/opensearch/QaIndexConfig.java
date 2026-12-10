package com.cat.simple.ai.opensearch;

import com.cat.common.opensearch.OpenSearchService;
import com.cat.common.opensearch.spi.IndexConfigurable;
import com.cat.simple.ai.constant.AiConstants;
import lombok.RequiredArgsConstructor;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.indices.CreateIndexRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * QA 问答向量化 OpenSearch 索引定义（逻辑索引名 {@code qa}，IK 分词 + 1024 维 KNN 向量）
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "cat.opensearch", name = "enabled", havingValue = "true", matchIfMissing = true)
public class QaIndexConfig implements IndexConfigurable {

    private final OpenSearchService openSearchService;

    @Override
    public CreateIndexRequest createIndexRequest() {
        return new CreateIndexRequest.Builder()
                .index(openSearchService.makeIndexName(AiConstants.QA_INDEX))
                .settings(s -> s
                        .numberOfShards(1)
                        .numberOfReplicas(1)
                        .knn(true)
                        .customSettings(Map.of(
                                "index.knn.derived_source.enabled", JsonData.of(false)
                        ))
                )
                .mappings(m -> m
                        .properties("id", p -> p.keyword(k -> k))
                        .properties("sessionId", p -> p.keyword(k -> k))
                        .properties("questionMessageId", p -> p.keyword(k -> k))
                        .properties("question", p -> p.text(t -> t
                                .analyzer("ik_max_word")
                                .searchAnalyzer("ik_smart")
                                .fields("question_keyword", f -> f.keyword(k -> k.ignoreAbove(256)))
                        ))
                        .properties("questionEmbeddings", p -> p.knnVector(k -> k
                                .dimension(1024)
                                .spaceType("l2")
                                .mode("on_disk")
                        ))
                        .properties("answerMessageId", p -> p.keyword(k -> k))
                        .properties("answer", p -> p.text(t -> t
                                .analyzer("ik_max_word")
                                .searchAnalyzer("ik_smart")
                                .fields("answer_keyword", f -> f.keyword(k -> k.ignoreAbove(256)))
                        ))
                        .properties("answerEmbeddings", p -> p.knnVector(k -> k
                                .dimension(1024)
                                .spaceType("l2")
                                .mode("on_disk")
                        ))
                        .properties("createBy", p -> p.keyword(k -> k))
                        .properties("createTime", p -> p.date(d -> d
                                .format("yyyy-MM-dd HH:mm:ss||yyyy-MM-dd'T'HH:mm:ss.SSS||epoch_millis")
                        ))
                )
                .build();
    }

}
