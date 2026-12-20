package com.cat.simple.gandashi.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.CursorCodec;
import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.opensearch.OpenSearchService;
import com.cat.common.rocketmq.RocketMqService;
import com.cat.simple.ai.langchain4j.vector.VectorService;
import com.cat.simple.gandashi.config.GanDaShiProperties;
import com.cat.simple.gandashi.constant.GanDaShiConstants;
import com.cat.simple.gandashi.mapper.GanDaShiPostMapper;
import com.cat.simple.gandashi.model.dto.GanDaShiPostCreateDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiPostCursorQueryDTO;
import com.cat.simple.gandashi.model.dto.GanDaShiPostQueryDTO;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDO;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDetail;
import com.cat.simple.gandashi.model.entity.GanDaShiPostDocument;
import com.cat.simple.gandashi.model.vo.GanDaShiPostVO;
import com.cat.simple.gandashi.mq.GanDaShiVectorConsumer;
import com.cat.simple.gandashi.mq.GanDaShiVectorProducer;
import com.cat.simple.gandashi.opensearch.GanDaShiIndexConfig;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.system.model.entity.UserDO;
import com.cat.simple.system.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.rocketmq.common.message.MessageExt;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.opensearch.client.opensearch._types.SortOptions;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch.core.search.SourceConfig;
import org.opensearch.client.opensearch.indices.CreateIndexRequest;
import org.springframework.beans.factory.ObjectProvider;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GanDaShiPostServiceImpl 与 OpenSearch/MQ 向量管道单元测试")
class GanDaShiPostAndPipelineTest {

    @Mock
    private GanDaShiPostMapper ganDaShiPostMapper;
    @Mock
    private UserService userService;
    @Mock
    private ObjectProvider<OpenSearchService> openSearchServiceProvider;
    @Mock
    private OpenSearchService openSearchService;
    @Mock
    private GanDaShiVectorProducer ganDaShiVectorProducer;
    @Mock
    private RocketMqService rocketMqService;
    @Mock
    private VectorService vectorService;

    private GanDaShiPostServiceImpl postService;

    @BeforeEach
    void setUp() {
        postService = new GanDaShiPostServiceImpl(
                ganDaShiPostMapper,
                userService,
                openSearchServiceProvider,
                ganDaShiVectorProducer
        );
        TestSecuritySupport.setCurrentUser(
                TestSecuritySupport.user(7, "alice", "爱丽丝", List.of(2), List.of(), false));
    }

    @AfterEach
    void tearDown() {
        TestSecuritySupport.clear();
    }

    @Test
    @DisplayName("发帖应自动补默认标题与 100 字摘要，并在提交后同步 OpenSearch 与投递向量化 MQ")
    void addPostShouldGenerateTitleDigestAndTriggerSideEffects() {
        assertThatThrownBy(() -> postService.add(new GanDaShiPostCreateDTO().setContent("  ")))
                .isInstanceOf(BaseBusinessException.class);

        when(openSearchServiceProvider.getIfAvailable()).thenReturn(openSearchService);
        doAnswer(inv -> {
            GanDaShiPostDO arg = inv.getArgument(0);
            arg.setId(101);
            return 1;
        }).when(ganDaShiPostMapper).insert(any(GanDaShiPostDO.class));

        String longText = "a".repeat(150);
        Integer postId = postService.add(new GanDaShiPostCreateDTO()
                .setContent("<p>正文</p>")
                .setText(longText));

        assertThat(postId).isEqualTo(101);
        ArgumentCaptor<GanDaShiPostDO> doCaptor = ArgumentCaptor.forClass(GanDaShiPostDO.class);
        verify(ganDaShiPostMapper).insert(doCaptor.capture());
        assertThat(doCaptor.getValue().getTitle()).isEqualTo(GanDaShiConstants.DEFAULT_TITLE);
        assertThat(doCaptor.getValue().getDigest()).hasSize(100);
        assertThat(doCaptor.getValue().getCreateBy()).isEqualTo("7");

        ArgumentCaptor<GanDaShiPostDocument> docCaptor = ArgumentCaptor.forClass(GanDaShiPostDocument.class);
        verify(openSearchService).index(eq(GanDaShiConstants.POST_INDEX), eq("101"), docCaptor.capture());
        assertThat(docCaptor.getValue().getCreateUsername()).isEqualTo("alice");
        assertThat(docCaptor.getValue().getCreateByName()).isEqualTo("爱丽丝");
        verify(ganDaShiVectorProducer).send(docCaptor.getValue());
    }

    @Test
    @DisplayName("删帖与详情浏览量递增应校验存在性并安全同步 OpenSearch")
    void deleteAndInfoShouldValidateExistenceAndSyncOpenSearch() {
        assertThatThrownBy(() -> postService.delete(null)).isInstanceOf(BaseBusinessException.class);
        when(ganDaShiPostMapper.selectById(99)).thenReturn(null);
        assertThatThrownBy(() -> postService.delete(99)).isInstanceOf(BaseBusinessException.class);

        // 非本人非管理员删他人帖子 -> 403
        when(ganDaShiPostMapper.selectById(11)).thenReturn(new GanDaShiPostDO().setId(11).setCreateBy("999"));
        assertThatThrownBy(() -> postService.delete(11))
                .isInstanceOf(BaseBusinessException.class)
                .extracting(e -> ((BaseBusinessException) e).getCode())
                .isEqualTo(HttpResultStatus.FORBIDDEN.code());
        verify(ganDaShiPostMapper, never()).deleteById(11);

        // 本人删自己帖子 -> 成功
        when(ganDaShiPostMapper.selectById(10)).thenReturn(new GanDaShiPostDO().setId(10).setCreateBy("7"));
        when(openSearchServiceProvider.getIfAvailable()).thenReturn(openSearchService);
        postService.delete(10);
        verify(ganDaShiPostMapper).deleteById(10);
        verify(openSearchService).update(eq(GanDaShiConstants.POST_INDEX), eq("10"), any(GanDaShiPostDocument.class), eq(GanDaShiPostDocument.class));

        // 管理员删他人帖子 -> 成功
        TestSecuritySupport.setCurrentUser(TestSecuritySupport.adminUser());
        postService.delete(11);
        verify(ganDaShiPostMapper).deleteById(11);
        TestSecuritySupport.setCurrentUser(
                TestSecuritySupport.user(7, "alice", "爱丽丝", List.of(2), List.of(), false));

        assertThatThrownBy(() -> postService.info(null)).isInstanceOf(BaseBusinessException.class);
        when(ganDaShiPostMapper.selectPostDetailById(88)).thenReturn(null);
        assertThatThrownBy(() -> postService.info(88)).isInstanceOf(BaseBusinessException.class);

        GanDaShiPostDetail detail = new GanDaShiPostDetail();
        detail.setId(10);
        detail.setTitle("好文");
        detail.setViewCount(null);
        detail.setCreateByName("爱丽丝");
        when(ganDaShiPostMapper.selectPostDetailById(10)).thenReturn(detail);

        GanDaShiPostVO vo = postService.info(10);
        assertThat(vo.getViewCount()).isEqualTo(1);
        verify(ganDaShiPostMapper).incrementViewCount(10);
        verify(openSearchService, org.mockito.Mockito.times(2))
                .update(eq(GanDaShiConstants.POST_INDEX), eq("10"), any(GanDaShiPostDocument.class), eq(GanDaShiPostDocument.class));
    }

    @Test
    @DisplayName("分页检索应支持 createUsername 解析、OpenSearch 检索、异常降级与 10000 条深度分页回查 MySQL")
    void queryPageShouldHandleUsernameOpenSearchFallbackAndDeepPagination() {
        // 1. 不存在的用户名直接返回空分页
        GanDaShiPostQueryDTO unknownUserQuery = new GanDaShiPostQueryDTO().setCreateUsername("ghost");
        when(userService.getByUsername("ghost")).thenReturn(null);
        PageResult<GanDaShiPostVO> emptyRes = postService.queryPage(unknownUserQuery);
        assertThat(emptyRes.getTotal()).isZero();
        verify(ganDaShiPostMapper, never()).selectPostPage(any(), any());

        // 2. 正常走 OpenSearch（含 createUsername -> userId 解析）
        UserDO alice = new UserDO();
        alice.setId(7);
        when(userService.getByUsername("alice")).thenReturn(alice);
        when(openSearchServiceProvider.getIfAvailable()).thenReturn(openSearchService);
        GanDaShiPostDocument doc = new GanDaShiPostDocument().setId(1).setTitle("OpenSearch 命中");
        when(openSearchService.searchPage(
                eq(GanDaShiConstants.POST_INDEX), any(), any(Query.class), any(SourceConfig.class),
                eq(GanDaShiPostDocument.class), any(SortOptions[].class)))
                .thenReturn(PageResult.of(List.of(doc), 1L, 1L, 10L));

        GanDaShiPostQueryDTO osQuery = new GanDaShiPostQueryDTO().setCreateUsername("alice");
        osQuery.setSearch("检索");
        PageResult<GanDaShiPostVO> osRes = postService.queryPage(osQuery);
        assertThat(osRes.getRecords()).hasSize(1);
        assertThat(osRes.getRecords().getFirst().getTitle()).isEqualTo("OpenSearch 命中");

        // 3. OpenSearch 抛异常自动降级 MySQL
        when(openSearchService.searchPage(
                eq(GanDaShiConstants.POST_INDEX), any(), any(Query.class), any(SourceConfig.class),
                eq(GanDaShiPostDocument.class), any(SortOptions[].class)))
                .thenThrow(new RuntimeException("connection refused"));
        GanDaShiPostDetail dbDetail = new GanDaShiPostDetail();
        dbDetail.setId(2);
        dbDetail.setTitle("MySQL 降级结果");
        Page<GanDaShiPostDetail> dbPage = new Page<>(1, 10, 1);
        dbPage.setRecords(List.of(dbDetail));
        when(ganDaShiPostMapper.selectPostPage(any(), any())).thenReturn(dbPage);

        PageResult<GanDaShiPostVO> fallbackRes = postService.queryPage(new GanDaShiPostQueryDTO());
        assertThat(fallbackRes.getRecords()).hasSize(1);
        assertThat(fallbackRes.getRecords().getFirst().getTitle()).isEqualTo("MySQL 降级结果");

        // 4. 超过 10000 条深度分页直接回查 MySQL
        GanDaShiPostQueryDTO deepQuery = new GanDaShiPostQueryDTO();
        deepQuery.setCurrent(1001L);
        deepQuery.setSize(10L);
        PageResult<GanDaShiPostVO> deepRes = postService.queryPage(deepQuery);
        assertThat(deepRes.getRecords()).hasSize(1);
    }

    @Test
    @DisplayName("主贴游标分页应支持 OpenSearch search_after、非法游标 400 拦截及故障降级 MySQL Keyset 双向续接")
    void cursorPageShouldSupportOpenSearchAndSmoothMysqlFallback() {
        // 1. 不存在的用户名直接返回空游标结果
        when(userService.getByUsername("ghost")).thenReturn(null);
        CursorResult<GanDaShiPostVO> emptyRes = postService.cursorPage(
                new GanDaShiPostCursorQueryDTO().setCreateUsername("ghost"));
        assertThat(emptyRes.getRecords()).isEmpty();
        assertThat(emptyRes.isHasMore()).isFalse();
        verify(ganDaShiPostMapper, never()).selectPostCursor(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());

        // 2. 非法游标直接抛 400，不误触发 MySQL 降级
        GanDaShiPostCursorQueryDTO badCursorQuery = new GanDaShiPostCursorQueryDTO();
        badCursorQuery.setCursor("invalid-cursor!!!");
        assertThatThrownBy(() -> postService.cursorPage(badCursorQuery))
                .isInstanceOf(BaseBusinessException.class)
                .extracting(e -> ((BaseBusinessException) e).getCode())
                .isEqualTo(HttpResultStatus.BAD_REQUEST.code());

        // 3. OpenSearch 正常命中游标深分页
        UserDO alice = new UserDO();
        alice.setId(7);
        when(userService.getByUsername("alice")).thenReturn(alice);
        when(openSearchServiceProvider.getIfAvailable()).thenReturn(openSearchService);
        LocalDateTime t1 = LocalDateTime.of(2026, 12, 20, 20, 0, 0);
        String osNextCursor = CursorCodec.encodeTimeAndId(t1, 100);
        GanDaShiPostDocument osDoc = new GanDaShiPostDocument().setId(100).setTitle("OS游标帖").setCreateTime(t1);
        when(openSearchService.searchCursor(
                eq(GanDaShiConstants.POST_INDEX), any(), any(Query.class), any(SourceConfig.class),
                eq(GanDaShiPostDocument.class), any(SortOptions[].class)))
                .thenReturn(CursorResult.of(List.of(osDoc), true, osNextCursor, 1));

        GanDaShiPostCursorQueryDTO osQuery = new GanDaShiPostCursorQueryDTO().setCreateUsername("alice");
        osQuery.setSize(1);
        CursorResult<GanDaShiPostVO> osRes = postService.cursorPage(osQuery);
        assertThat(osRes.getRecords()).extracting(GanDaShiPostVO::getId).containsExactly(100);
        assertThat(osRes.isHasMore()).isTrue();
        assertThat(osRes.getNextCursor()).isEqualTo(osNextCursor);

        // 4. OpenSearch 异常时携同一份 osNextCursor 平滑降级 MySQL Keyset 续接
        when(openSearchService.searchCursor(
                eq(GanDaShiConstants.POST_INDEX), any(), any(Query.class), any(SourceConfig.class),
                eq(GanDaShiPostDocument.class), any(SortOptions[].class)))
                .thenThrow(new RuntimeException("opensearch timeout"));
        LocalDateTime t2 = LocalDateTime.of(2026, 12, 20, 19, 59, 0);
        GanDaShiPostDetail d99 = new GanDaShiPostDetail();
        d99.setId(99);
        d99.setTitle("DB续接帖99");
        d99.setCreateTime(t2);
        GanDaShiPostDetail d98 = new GanDaShiPostDetail();
        d98.setId(98);
        d98.setTitle("DB续接帖98");
        d98.setCreateTime(t2.minusMinutes(1));
        when(ganDaShiPostMapper.selectPostCursor(any(), eq(t1), eq(100), eq(2)))
                .thenReturn(List.of(d99, d98));

        GanDaShiPostCursorQueryDTO fallbackQuery = new GanDaShiPostCursorQueryDTO();
        fallbackQuery.setCursor(osNextCursor);
        fallbackQuery.setSize(1);
        CursorResult<GanDaShiPostVO> fallbackRes = postService.cursorPage(fallbackQuery);
        assertThat(fallbackRes.getRecords()).extracting(GanDaShiPostVO::getId).containsExactly(99);
        assertThat(fallbackRes.isHasMore()).isTrue();
        CursorCodec.TimeIdCursor nextDecoded = CursorCodec.decodeTimeAndIntId(fallbackRes.getNextCursor());
        assertThat(nextDecoded.time()).isEqualTo(t2);
        assertThat(nextDecoded.id()).isEqualTo(99);
    }

    @Test
    @DisplayName("GanDaShiIndexConfig、Producer 与 Consumer 向量化管道应正确工作")
    void indexConfigProducerAndConsumerShouldWork() throws Exception {
        when(openSearchService.makeIndexName(GanDaShiConstants.POST_INDEX)).thenReturn("joker-box_dev_gan_da_shi");
        GanDaShiIndexConfig indexConfig = new GanDaShiIndexConfig(openSearchService);
        CreateIndexRequest req = indexConfig.createIndexRequest();
        assertThat(req.index()).isEqualTo("joker-box_dev_gan_da_shi");
        assertThat(req.settings().knn()).isTrue();
        assertThat(req.mappings().properties()).containsKeys("title", "text", "textEmbeddings", "deleted", "viewCount");

        @SuppressWarnings("unchecked")
        ObjectProvider<RocketMqService> mqProvider = mock(ObjectProvider.class);
        GanDaShiProperties props = new GanDaShiProperties();
        GanDaShiVectorProducer producer = new GanDaShiVectorProducer(mqProvider, props);
        GanDaShiPostDocument doc = new GanDaShiPostDocument()
                .setId(55)
                .setTitle("测试帖")
                .setText("干大事正文内容")
                .setCreateTime(LocalDateTime.of(2026, 12, 11, 1, 0, 0));

        when(mqProvider.getIfAvailable()).thenReturn(null);
        producer.send(doc);
        verify(rocketMqService, never()).syncSend(any(), any(), any());

        when(mqProvider.getIfAvailable()).thenReturn(rocketMqService);
        producer.send(doc);
        verify(rocketMqService).syncSend("topic_ganDaShi_vector", doc, "55");

        // Consumer
        when(openSearchServiceProvider.getIfAvailable()).thenReturn(openSearchService);
        when(vectorService.vector("干大事正文内容")).thenReturn(List.of(0.5f, 0.6f));
        when(openSearchService.index(eq(GanDaShiConstants.POST_INDEX), eq("55"), any(GanDaShiPostDocument.class)))
                .thenReturn(true);

        GanDaShiVectorConsumer consumer = new GanDaShiVectorConsumer(openSearchServiceProvider, vectorService);
        MessageExt rawMsg = new MessageExt();
        rawMsg.setTopic("joker-box_dev_topic_ganDaShi_vector");
        rawMsg.setMsgId("m-55");
        ObjectMapper om = new ObjectMapper();
        om.findAndRegisterModules();
        rawMsg.setBody(om.writeValueAsString(doc).getBytes(StandardCharsets.UTF_8));
        consumer.onMessage(rawMsg);

        ArgumentCaptor<GanDaShiPostDocument> indexedCaptor = ArgumentCaptor.forClass(GanDaShiPostDocument.class);
        verify(openSearchService).index(eq(GanDaShiConstants.POST_INDEX), eq("55"), indexedCaptor.capture());
        assertThat(indexedCaptor.getValue().getTextEmbeddings()).containsExactly(0.5f, 0.6f);
    }

}
