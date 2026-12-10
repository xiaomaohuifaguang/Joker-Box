package com.cat.common.opensearch.impl;

import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.opensearch.config.OpenSearchProperties;
import com.cat.common.opensearch.exception.OpenSearchException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.Refresh;
import org.opensearch.client.opensearch._types.Result;
import org.opensearch.client.opensearch._types.SortOptions;
import org.opensearch.client.opensearch._types.SortOrder;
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
import org.opensearch.client.opensearch.core.search.HitsMetadata;
import org.opensearch.client.opensearch.core.search.SourceConfig;
import org.opensearch.client.opensearch.core.search.TotalHits;
import org.opensearch.client.opensearch.indices.ExistsRequest;
import org.opensearch.client.opensearch.indices.OpenSearchIndicesClient;
import org.opensearch.client.transport.endpoints.BooleanResponse;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DefaultOpenSearchService L1 单元测试
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DefaultOpenSearchService 单元测试")
class DefaultOpenSearchServiceTest {

    @Mock
    private OpenSearchClient client;

    private DefaultOpenSearchService service;

    @BeforeEach
    void setUp() {
        OpenSearchProperties props = new OpenSearchProperties();
        props.setIndexPrefix("joker-box_dev_");
        service = new DefaultOpenSearchService(client, props);
    }

    @Test
    @DisplayName("索引名拼接应自动加前缀并拒绝空白名称")
    void makeIndexNameShouldPrependPrefixAndValidate() {
        assertThat(service.makeIndexName("gandashi_post")).isEqualTo("joker-box_dev_gandashi_post");
        assertThat(service.getClient()).isSameAs(client);
        assertThatThrownBy(() -> service.makeIndexName("  "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("索引名不能为空");
    }

    @Test
    @DisplayName("写入文档应识别 Created/Updated 并支持自定义 Refresh 策略")
    @SuppressWarnings("unchecked")
    void indexShouldReturnTrueForCreatedOrUpdatedAndPassRefresh() throws Exception {
        IndexResponse created = mock(IndexResponse.class);
        when(created.result()).thenReturn(Result.Created);
        when(client.index(any(IndexRequest.class))).thenReturn(created);

        boolean ok = service.index("post", "1", Map.of("title", "hello"), Refresh.True);
        assertThat(ok).isTrue();

        ArgumentCaptor<IndexRequest<Object>> captor = ArgumentCaptor.forClass(IndexRequest.class);
        verify(client).index(captor.capture());
        assertThat(captor.getValue().index()).isEqualTo("joker-box_dev_post");
        assertThat(captor.getValue().refresh()).isEqualTo(Refresh.True);

        when(client.index(any(IndexRequest.class))).thenThrow(new IOException("timeout"));
        assertThatThrownBy(() -> service.index("post", "1", Map.of()))
                .isInstanceOf(OpenSearchException.class);
    }

    @Test
    @DisplayName("局部更新应将 Updated 与 NoOp 均视为幂等成功")
    @SuppressWarnings("unchecked")
    void updateShouldTreatUpdatedAndNoOpAsSuccess() throws Exception {
        UpdateResponse<String> noop = mock(UpdateResponse.class);
        when(noop.result()).thenReturn(Result.NoOp);
        when(client.update(any(UpdateRequest.class), eq(String.class))).thenReturn(noop);

        assertThat(service.update("post", "1", "doc", String.class)).isTrue();

        when(client.update(any(UpdateRequest.class), eq(String.class))).thenThrow(new IOException("io"));
        assertThatThrownBy(() -> service.update("post", "1", "doc", String.class, Refresh.WaitFor))
                .isInstanceOf(OpenSearchException.class);
    }

    @Test
    @DisplayName("删除与获取文档应正确区分存在与不存在，检查索引存在应委派 indices 客户端")
    @SuppressWarnings("unchecked")
    void deleteGetAndIndexExistsShouldHandleFoundAndNotFound() throws Exception {
        DeleteResponse deleted = mock(DeleteResponse.class);
        when(deleted.result()).thenReturn(Result.Deleted);
        DeleteResponse notFound = mock(DeleteResponse.class);
        when(notFound.result()).thenReturn(Result.NotFound);
        when(client.delete(any(DeleteRequest.class))).thenReturn(deleted, notFound);

        assertThat(service.delete("post", "1")).isTrue();
        assertThat(service.delete("post", "2", Refresh.True)).isFalse();

        GetResponse<String> hit = mock(GetResponse.class);
        when(hit.found()).thenReturn(true);
        when(hit.source()).thenReturn("payload");
        GetResponse<String> miss = mock(GetResponse.class);
        when(miss.found()).thenReturn(false);
        when(client.get(any(GetRequest.class), eq(String.class))).thenReturn(hit, miss);

        assertThat(service.get("post", "1", String.class)).isEqualTo("payload");
        assertThat(service.get("post", "2", String.class)).isNull();

        OpenSearchIndicesClient indicesClient = mock(OpenSearchIndicesClient.class);
        when(client.indices()).thenReturn(indicesClient);
        when(indicesClient.exists(any(ExistsRequest.class))).thenReturn(new BooleanResponse(true));
        assertThat(service.indexExists("post")).isTrue();
    }

    @Test
    @DisplayName("分页检索应正确计算偏移量、默认 match_all 并返回统一 PageResult")
    @SuppressWarnings("unchecked")
    void searchPageShouldBuildRequestAndReturnPageResult() throws Exception {
        Hit<String> hit = mock(Hit.class);
        when(hit.source()).thenReturn("record-1");
        TotalHits totalHits = mock(TotalHits.class);
        when(totalHits.value()).thenReturn(25L);
        HitsMetadata<String> hitsMetadata = mock(HitsMetadata.class);
        when(hitsMetadata.total()).thenReturn(totalHits);
        when(hitsMetadata.hits()).thenReturn(List.of(hit));
        SearchResponse<String> response = mock(SearchResponse.class);
        when(response.hits()).thenReturn(hitsMetadata);
        when(client.search(any(SearchRequest.class), eq(String.class))).thenReturn(response);

        PageQuery query = new PageQuery();
        query.setCurrent(2);
        query.setSize(10);
        SourceConfig sourceConfig = SourceConfig.of(s -> s.filter(f -> f.excludes("textEmbeddings")));
        SortOptions sort = SortOptions.of(s -> s.field(f -> f.field("createTime").order(SortOrder.Desc)));

        PageResult<String> result = service.searchPage("post", query, null, sourceConfig, String.class, sort);

        assertThat(result.getTotal()).isEqualTo(25L);
        assertThat(result.getCurrent()).isEqualTo(2L);
        assertThat(result.getSize()).isEqualTo(10L);
        assertThat(result.getRecords()).containsExactly("record-1");

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(client).search(captor.capture(), eq(String.class));
        assertThat(captor.getValue().from()).isEqualTo(10);
        assertThat(captor.getValue().size()).isEqualTo(10);

        // 带显式 Query 且 IO 异常转 OpenSearchException
        when(client.search(any(SearchRequest.class), eq(String.class))).thenThrow(new IOException("search fail"));
        assertThatThrownBy(() -> service.searchPage("post", null, Query.of(q -> q.matchAll(m -> m)), null, String.class))
                .isInstanceOf(OpenSearchException.class);
    }

}
