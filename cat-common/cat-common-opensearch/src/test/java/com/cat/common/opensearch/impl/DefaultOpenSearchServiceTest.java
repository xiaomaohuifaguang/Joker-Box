package com.cat.common.opensearch.impl;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.CursorCodec;
import com.cat.common.model.page.CursorQuery;
import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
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
import org.opensearch.client.opensearch._types.FieldValue;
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

    @Test
    @DisplayName("游标深分页检索应基于 search_after 多查 1 条判定 hasMore、关闭 trackTotalHits 并编解码游标")
    @SuppressWarnings("unchecked")
    void searchCursorShouldUseSearchAfterAndEncodeNextCursor() throws Exception {
        SortOptions sortTime = SortOptions.of(s -> s.field(f -> f.field("createTime").order(SortOrder.Desc)));
        SortOptions sortId = SortOptions.of(s -> s.field(f -> f.field("id").order(SortOrder.Desc)));

        // 缺少排序条件应直接拒绝
        assertThatThrownBy(() -> service.searchCursor("post", new CursorQuery(), null, null, String.class))
                .isInstanceOf(IllegalArgumentException.class);

        // 首屏查询返回 size + 1 条 -> hasMore=true，截断为 2 条并编码第 2 条的 sort 作为 nextCursor
        Hit<String> h1 = mock(Hit.class);
        when(h1.source()).thenReturn("p-30");
        Hit<String> h2 = mock(Hit.class);
        when(h2.source()).thenReturn("p-29");
        when(h2.sort()).thenReturn(List.of(FieldValue.of(1766166680000L), FieldValue.of(29L)));
        Hit<String> h3 = mock(Hit.class);
        HitsMetadata<String> firstHits = mock(HitsMetadata.class);
        when(firstHits.hits()).thenReturn(List.of(h1, h2, h3));
        SearchResponse<String> firstResp = mock(SearchResponse.class);
        when(firstResp.hits()).thenReturn(firstHits);
        when(client.search(any(SearchRequest.class), eq(String.class))).thenReturn(firstResp);

        CursorResult<String> firstPage = service.searchCursor(
                "post", new CursorQuery().setSize(2), null, null, String.class, sortTime, sortId);
        assertThat(firstPage.getRecords()).containsExactly("p-30", "p-29");
        assertThat(firstPage.isHasMore()).isTrue();
        assertThat(firstPage.getNextCursor()).isNotBlank();
        assertThat(CursorCodec.decodeValues(firstPage.getNextCursor())).containsExactly(1766166680000L, 29L);

        ArgumentCaptor<SearchRequest> firstReqCaptor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(client).search(firstReqCaptor.capture(), eq(String.class));
        assertThat(firstReqCaptor.getValue().size()).isEqualTo(3);
        assertThat(firstReqCaptor.getValue().from()).isNull();
        assertThat(firstReqCaptor.getValue().trackTotalHits().enabled()).isFalse();
        assertThat(firstReqCaptor.getValue().searchAfter()).isEmpty();

        // 下一页带入 nextCursor -> searchAfter 透传至 SearchRequest，返回不足 size + 1 条时 hasMore=false
        Hit<String> h4 = mock(Hit.class);
        when(h4.source()).thenReturn("p-28");
        HitsMetadata<String> secondHits = mock(HitsMetadata.class);
        when(secondHits.hits()).thenReturn(List.of(h4));
        SearchResponse<String> secondResp = mock(SearchResponse.class);
        when(secondResp.hits()).thenReturn(secondHits);
        when(client.search(any(SearchRequest.class), eq(String.class))).thenReturn(secondResp);

        CursorResult<String> secondPage = service.searchCursor(
                "post",
                new CursorQuery().setCursor(firstPage.getNextCursor()).setSize(2),
                null, null, String.class, sortTime, sortId);
        assertThat(secondPage.getRecords()).containsExactly("p-28");
        assertThat(secondPage.isHasMore()).isFalse();
        assertThat(secondPage.getNextCursor()).isNull();

        ArgumentCaptor<SearchRequest> allReqs = ArgumentCaptor.forClass(SearchRequest.class);
        verify(client, org.mockito.Mockito.times(2)).search(allReqs.capture(), eq(String.class));
        SearchRequest secondReq = allReqs.getAllValues().get(1);
        assertThat(secondReq.searchAfter()).hasSize(2);
        assertThat(secondReq.searchAfter().get(0).longValue()).isEqualTo(1766166680000L);
        assertThat(secondReq.searchAfter().get(1).longValue()).isEqualTo(29L);

        // 游标元组长度与排序字段数不匹配 -> 400 业务异常
        String mismatchedCursor = CursorCodec.encodeId(99);
        assertThatThrownBy(() -> service.searchCursor(
                "post", new CursorQuery().setCursor(mismatchedCursor), null, null, String.class, sortTime, sortId))
                .isInstanceOf(BaseBusinessException.class)
                .extracting(e -> ((BaseBusinessException) e).getCode())
                .isEqualTo(HttpResultStatus.BAD_REQUEST.code());
    }

}
