package com.cat.simple.gandashi.opensearch;

import com.cat.common.opensearch.OpenSearchService;
import com.cat.common.opensearch.spi.IndexConfigurable;
import com.cat.simple.gandashi.constant.GanDaShiConstants;
import lombok.RequiredArgsConstructor;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.indices.CreateIndexRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 干大事主贴 OpenSearch 索引定义（逻辑索引名 {@code gan_da_shi}，
 * IK 分词 + Unigram/Bigram 定长 n-gram + lowercase normalizer + 1024 维 KNN 向量）
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "cat.opensearch", name = "enabled", havingValue = "true", matchIfMissing = true)
public class GanDaShiIndexConfig implements IndexConfigurable {

    public static final String UNIGRAM_TOKENIZER = "cat_unigram_tokenizer";
    public static final String BIGRAM_TOKENIZER = "cat_bigram_tokenizer";
    public static final String UNIGRAM_ANALYZER = "cat_unigram_analyzer";
    public static final String BIGRAM_ANALYZER = "cat_bigram_analyzer";
    public static final String LOWERCASE_NORMALIZER = "cat_lowercase_normalizer";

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
                        .analysis(a -> a
                                .tokenizer(UNIGRAM_TOKENIZER, t -> t
                                        .definition(d -> d.ngram(n -> n.minGram(1).maxGram(1).tokenChars(List.of()))))
                                .tokenizer(BIGRAM_TOKENIZER, t -> t
                                        .definition(d -> d.ngram(n -> n.minGram(2).maxGram(2).tokenChars(List.of()))))
                                .analyzer(UNIGRAM_ANALYZER, an -> an
                                        .custom(c -> c.tokenizer(UNIGRAM_TOKENIZER).filter("lowercase")))
                                .analyzer(BIGRAM_ANALYZER, an -> an
                                        .custom(c -> c.tokenizer(BIGRAM_TOKENIZER).filter("lowercase")))
                                .normalizer(LOWERCASE_NORMALIZER, n -> n
                                        .custom(c -> c.filter("lowercase")))
                        )
                )
                .mappings(m -> m
                        .properties("id", p -> p.integer(i -> i))
                        .properties("title", p -> p.text(t -> t
                                .analyzer("ik_max_word")
                                .searchAnalyzer("ik_smart")
                                .fields("ngram", f -> f.text(nt -> nt
                                        .analyzer(UNIGRAM_ANALYZER)
                                        .searchAnalyzer(UNIGRAM_ANALYZER)))
                                .fields("keyword", f -> f.keyword(k -> k
                                        .ignoreAbove(256)
                                        .normalizer(LOWERCASE_NORMALIZER)))
                        ))
                        .properties("text", p -> p.text(t -> t
                                .analyzer("ik_max_word")
                                .searchAnalyzer("ik_smart")
                                .fields("ngram", f -> f.text(nt -> nt
                                        .analyzer(BIGRAM_ANALYZER)
                                        .searchAnalyzer(BIGRAM_ANALYZER)))
                        ))
                        // 富文本 HTML 含大量标签，仅保留于 _source 不建倒排；用 text 而非 keyword 避免长内容超 32KB doc_values 限制
                        .properties("content", p -> p.text(t -> t.index(false)))
                        .properties("digest", p -> p.text(t -> t.index(false)))
                        .properties("deleted", p -> p.keyword(k -> k))
                        .properties("createBy", p -> p.keyword(k -> k))
                        .properties("createUsername", p -> p.keyword(k -> k
                                .ignoreAbove(64)
                                .normalizer(LOWERCASE_NORMALIZER)
                                .fields("ngram", f -> f.text(nt -> nt
                                        .analyzer(UNIGRAM_ANALYZER)
                                        .searchAnalyzer(UNIGRAM_ANALYZER)))
                        ))
                        .properties("createByName", p -> p.text(t -> t
                                .analyzer("ik_max_word")
                                .searchAnalyzer("ik_smart")
                                .fields("keyword", f -> f.keyword(k -> k.ignoreAbove(128)))
                                .fields("ngram", f -> f.text(nt -> nt
                                        .analyzer(UNIGRAM_ANALYZER)
                                        .searchAnalyzer(UNIGRAM_ANALYZER)))
                        ))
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
