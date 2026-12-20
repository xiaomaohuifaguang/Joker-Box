package com.cat.common.opensearch.impl;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.CursorCodec;
import com.cat.common.model.page.CursorQuery;
import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.opensearch.OpenSearchService;
import com.cat.common.opensearch.config.OpenSearchProperties;
import com.cat.common.opensearch.exception.OpenSearchException;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.opensearch._types.Refresh;
import org.opensearch.client.opensearch._types.Result;
import org.opensearch.client.opensearch._types.SortOptions;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch.core.DeleteRequest;
import org.opensearch.client.opensearch.core.DeleteResponse;
import org.opensearch.client.opensearch.core.GetRequest;
import org.opensearch.client.opensearch.core.GetResponse;
import org.opensearch.client.opensearch.core.IndexRequest;
import org.opensearch.client.opensearch.core.IndexResponse;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.opensearch.core.SearchResponse;
import org.opensearch.client.opensearch.core.UpdateRequest;
import org.opensearch.client.opensearch.core.UpdateResponse;
import org.opensearch.client.opensearch.core.search.Hit;
import org.opensearch.client.opensearch.core.search.SourceConfig;
import org.opensearch.client.opensearch.indices.ExistsRequest;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * 基于官方 {@link OpenSearchClient} 的默认 {@link OpenSearchService} 实现
 */
public class DefaultOpenSearchService implements OpenSearchService {

    private final OpenSearchClient client;
    private final String indexPrefix;

    public DefaultOpenSearchService(OpenSearchClient client, OpenSearchProperties properties) {
        this.client = Objects.requireNonNull(client, "OpenSearchClient 不能为空");
        this.indexPrefix = properties != null && properties.getIndexPrefix() != null
                ? properties.getIndexPrefix().trim()
                : "";
    }

    @Override
    public String makeIndexName(String indexName) {
        if (!StringUtils.hasText(indexName)) {
            throw new IllegalArgumentException("索引名不能为空");
        }
        return indexPrefix + indexName.trim();
    }

    @Override
    public <T> boolean index(String indexName, String id, T document, Refresh refresh) {
        String index = makeIndexName(indexName);
        IndexRequest.Builder<T> builder = new IndexRequest.Builder<T>()
                .index(index)
                .id(id)
                .document(document);
        if (refresh != null) {
            builder.refresh(refresh);
        }
        try {
            IndexResponse response = client.index(builder.build());
            Result result = response.result();
            return result == Result.Created || result == Result.Updated;
        } catch (IOException e) {
            throw new OpenSearchException("OpenSearch 写入文档失败，index=" + index + ", id=" + id, e);
        }
    }

    @Override
    public <T> boolean update(String indexName, String id, T partialDocument, Class<T> clazz, Refresh refresh) {
        String index = makeIndexName(indexName);
        UpdateRequest.Builder<T, T> builder = new UpdateRequest.Builder<T, T>()
                .index(index)
                .id(id)
                .doc(partialDocument);
        if (refresh != null) {
            builder.refresh(refresh);
        }
        try {
            UpdateResponse<T> response = client.update(builder.build(), clazz);
            Result result = response.result();
            // OpenSearch 局部更新内容未变化时返回 NoOp，业务上属于幂等成功
            return result == Result.Updated || result == Result.NoOp;
        } catch (IOException e) {
            throw new OpenSearchException("OpenSearch 局部更新失败，index=" + index + ", id=" + id, e);
        }
    }

    @Override
    public boolean delete(String indexName, String id, Refresh refresh) {
        String index = makeIndexName(indexName);
        DeleteRequest.Builder builder = new DeleteRequest.Builder()
                .index(index)
                .id(id);
        if (refresh != null) {
            builder.refresh(refresh);
        }
        try {
            DeleteResponse response = client.delete(builder.build());
            return response.result() == Result.Deleted;
        } catch (IOException e) {
            throw new OpenSearchException("OpenSearch 删除文档失败，index=" + index + ", id=" + id, e);
        }
    }

    @Override
    public <T> T get(String indexName, String id, Class<T> clazz) {
        String index = makeIndexName(indexName);
        GetRequest request = new GetRequest.Builder()
                .index(index)
                .id(id)
                .build();
        try {
            GetResponse<T> response = client.get(request, clazz);
            return response.found() ? response.source() : null;
        } catch (IOException e) {
            throw new OpenSearchException("OpenSearch 获取文档失败，index=" + index + ", id=" + id, e);
        }
    }

    @Override
    public boolean indexExists(String indexName) {
        String index = makeIndexName(indexName);
        try {
            return client.indices().exists(new ExistsRequest.Builder().index(index).build()).value();
        } catch (IOException e) {
            throw new OpenSearchException("OpenSearch 检查索引是否存在失败，index=" + index, e);
        }
    }

    @Override
    public <T> PageResult<T> searchPage(String indexName,
                                        PageQuery pageQuery,
                                        Query query,
                                        SourceConfig sourceConfig,
                                        Class<T> clazz,
                                        SortOptions... sortOptions) {
        String index = makeIndexName(indexName);
        long current = pageQuery == null ? PageQuery.DEFAULT_CURRENT : pageQuery.getSafeCurrent();
        long size = pageQuery == null ? PageQuery.DEFAULT_SIZE : pageQuery.getSafeSize();
        long offset = (current - 1) * size;
        if (offset > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("分页偏移量超出 OpenSearch 允许范围: " + offset);
        }

        SearchRequest searchRequest = SearchRequest.of(s -> {
            s.index(index)
                    .trackTotalHits(t -> t.enabled(true))
                    .query(query != null ? query : Query.of(q -> q.matchAll(m -> m)))
                    .from((int) offset)
                    .size((int) size);
            if (sourceConfig != null) {
                s.source(sourceConfig);
            }
            if (sortOptions != null && sortOptions.length > 0) {
                s.sort(Arrays.asList(sortOptions));
            }
            return s;
        });

        try {
            SearchResponse<T> response = client.search(searchRequest, clazz);
            long total = response.hits().total() != null ? response.hits().total().value() : 0L;
            List<T> records = response.hits().hits().stream()
                    .map(Hit::source)
                    .filter(Objects::nonNull)
                    .toList();
            return PageResult.of(records, total, current, size);
        } catch (IOException e) {
            throw new OpenSearchException("OpenSearch 分页检索失败，index=" + index, e);
        }
    }

    @Override
    public <T> CursorResult<T> searchCursor(String indexName,
                                            CursorQuery cursorQuery,
                                            Query query,
                                            SourceConfig sourceConfig,
                                            Class<T> clazz,
                                            SortOptions... sortOptions) {
        if (sortOptions == null || sortOptions.length == 0) {
            throw new IllegalArgumentException("OpenSearch 游标检索必须至少指定一个稳定排序条件");
        }
        String index = makeIndexName(indexName);
        int size = cursorQuery == null ? CursorQuery.DEFAULT_SIZE : cursorQuery.getSafeSize();
        List<FieldValue> searchAfter = decodeSearchAfter(cursorQuery, sortOptions.length);

        SearchRequest searchRequest = SearchRequest.of(s -> {
            s.index(index)
                    .trackTotalHits(t -> t.enabled(false))
                    .query(query != null ? query : Query.of(q -> q.matchAll(m -> m)))
                    .size(size + 1)
                    .sort(Arrays.asList(sortOptions));
            if (sourceConfig != null) {
                s.source(sourceConfig);
            }
            if (!searchAfter.isEmpty()) {
                s.searchAfter(searchAfter);
            }
            return s;
        });

        try {
            SearchResponse<T> response = client.search(searchRequest, clazz);
            List<Hit<T>> rawHits = response.hits().hits();
            if (rawHits == null || rawHits.isEmpty()) {
                return CursorResult.empty(size);
            }
            boolean hasMore = rawHits.size() > size;
            List<Hit<T>> keptHits = hasMore ? rawHits.subList(0, size) : rawHits;
            List<T> records = keptHits.stream()
                    .map(Hit::source)
                    .filter(Objects::nonNull)
                    .toList();
            String nextCursor = hasMore ? encodeSortCursor(keptHits.getLast().sort()) : null;
            return CursorResult.of(records, hasMore, nextCursor, size);
        } catch (IOException e) {
            throw new OpenSearchException("OpenSearch 游标检索失败，index=" + index, e);
        }
    }

    private static List<FieldValue> decodeSearchAfter(CursorQuery cursorQuery, int expectedSortCount) {
        if (cursorQuery == null || !cursorQuery.hasCursor()) {
            return List.of();
        }
        List<Object> decoded = CursorCodec.decodeValues(cursorQuery.getCursor());
        if (decoded.size() != expectedSortCount) {
            throw new BaseBusinessException(HttpResultStatus.BAD_REQUEST, "游标参数与排序条件不匹配");
        }
        List<FieldValue> values = new ArrayList<>(decoded.size());
        for (Object item : decoded) {
            if (item == null) {
                values.add(FieldValue.NULL);
            } else if (item instanceof Long l) {
                values.add(FieldValue.of(l));
            } else if (item instanceof Double d) {
                values.add(FieldValue.of(d));
            } else if (item instanceof Boolean b) {
                values.add(FieldValue.of(b));
            } else if (item instanceof String s) {
                values.add(FieldValue.of(s));
            } else {
                throw new BaseBusinessException(HttpResultStatus.BAD_REQUEST, "游标参数格式非法");
            }
        }
        return values;
    }

    private static String encodeSortCursor(List<FieldValue> sortValues) {
        if (sortValues == null || sortValues.isEmpty()) {
            return null;
        }
        List<Object> raw = new ArrayList<>(sortValues.size());
        for (FieldValue fv : sortValues) {
            if (fv == null) {
                raw.add(null);
                continue;
            }
            switch (fv._kind()) {
                case Long -> raw.add(fv.longValue());
                case Double -> raw.add(fv.doubleValue());
                case Boolean -> raw.add(fv.booleanValue());
                case String -> raw.add(fv.stringValue());
                case Null -> raw.add(null);
            }
        }
        return CursorCodec.encodeValues(raw);
    }

    @Override
    public OpenSearchClient getClient() {
        return client;
    }

}
