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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.json.stream.JsonGenerator;
import org.apache.rocketmq.common.message.MessageExt;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.opensearch.client.json.JsonpMapper;
import org.opensearch.client.json.PlainJsonSerializable;
import org.opensearch.client.json.jackson.JacksonJsonpMapper;
import org.opensearch.client.opensearch._types.SortOptions;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch.core.search.SourceConfig;
import org.opensearch.client.opensearch.indices.CreateIndexRequest;
import org.springframework.beans.factory.ObjectProvider;

import java.io.StringWriter;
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
    @DisplayName("发帖未传 text 时应自动剥离 HTML 标签并反转义实体生成纯文本与摘要")
    void addPostShouldExtractPlainTextFromHtmlWhenTextOmitted() {
        when(openSearchServiceProvider.getIfAvailable()).thenReturn(openSearchService);
        doAnswer(inv -> {
            GanDaShiPostDO arg = inv.getArgument(0);
            arg.setId(201);
            return 1;
        }).when(ganDaShiPostMapper).insert(any(GanDaShiPostDO.class));

        postService.add(new GanDaShiPostCreateDTO()
                .setTitle("富文本测试")
                .setContent("<p>第一段</p><script>alert(1)</script><p>31231231 &amp; 测试&nbsp;文本</p>")
                .setText(null));

        ArgumentCaptor<GanDaShiPostDO> doCaptor = ArgumentCaptor.forClass(GanDaShiPostDO.class);
        verify(ganDaShiPostMapper).insert(doCaptor.capture());
        assertThat(doCaptor.getValue().getText()).isEqualTo("第一段 31231231 & 测试 文本");
        assertThat(doCaptor.getValue().getDigest()).isEqualTo("第一段 31231231 & 测试 文本");

        ArgumentCaptor<GanDaShiPostDocument> docCaptor = ArgumentCaptor.forClass(GanDaShiPostDocument.class);
        verify(openSearchService).index(eq(GanDaShiConstants.POST_INDEX), eq("201"), docCaptor.capture());
        assertThat(docCaptor.getValue().getText()).isEqualTo("第一段 31231231 & 测试 文本");

        assertThat(GanDaShiPostServiceImpl.extractPlainText("<p><br/></p>")).isNull();
        assertThat(GanDaShiPostServiceImpl.extractPlainText("&amp;lt;tag&amp;gt;")).isEqualTo("&lt;tag&gt;");
    }

    @Test
    @DisplayName("buildPostSearchDsl 应全量走 bool.filter 并按关键词长度路由 n-gram 与拆词去重上限")
    void buildPostSearchDslShouldRouteByTermLengthAndUseFilter() throws Exception {
        // 1. 单字符：不扫描 text.ngram，仅 IK + title.ngram
        JsonNode oneChar = toJsonNode(GanDaShiPostServiceImpl.buildPostSearchDsl("1", null));
        assertThat(oneChar.path("bool").has("must")).isFalse();
        JsonNode oneCharFilters = oneChar.path("bool").path("filter");
        assertThat(oneCharFilters).hasSize(2);
        String oneCharClause = oneCharFilters.get(1).toString();
        assertThat(oneCharClause)
                .contains("\"minimum_should_match\":\"1\"")
                .contains("multi_match")
                .contains("\"title.ngram\"")
                .doesNotContain("\"text.ngram\"");

        // 2. 多字符：IK + title.ngram + text.ngram
        JsonNode threeChars = toJsonNode(GanDaShiPostServiceImpl.buildPostSearchDsl("312", "7"));
        assertThat(threeChars.path("bool").has("must")).isFalse();
        JsonNode threeCharsFilters = threeChars.path("bool").path("filter");
        assertThat(threeCharsFilters).hasSize(3);
        String threeCharsClause = threeCharsFilters.get(1).toString();
        assertThat(threeCharsClause)
                .contains("multi_match")
                .contains("\"match_phrase\"")
                .contains("\"title.ngram\"")
                .contains("\"text.ngram\"");

        // 3. 多词空白拆分与去重（AND 语义）：deleted + 嘻嘻 + 312
        JsonNode multiTerms = toJsonNode(GanDaShiPostServiceImpl.buildPostSearchDsl("嘻嘻  312  312", null));
        assertThat(multiTerms.path("bool").path("filter")).hasSize(3);

        // 4. 超过 5 个词时回退为单整体短语查询，控制 DSL 复杂度
        JsonNode tooManyTerms = toJsonNode(GanDaShiPostServiceImpl.buildPostSearchDsl("a b c d e f", null));
        assertThat(tooManyTerms.path("bool").path("filter")).hasSize(2);
        assertThat(tooManyTerms.path("bool").path("filter").get(1).toString()).contains("a b c d e f");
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

        ArgumentCaptor<SourceConfig> sourceCaptor = ArgumentCaptor.forClass(SourceConfig.class);
        verify(openSearchService).searchPage(
                eq(GanDaShiConstants.POST_INDEX), any(), any(Query.class), sourceCaptor.capture(),
                eq(GanDaShiPostDocument.class), any(SortOptions[].class));
        assertThat(sourceCaptor.getValue().filter().excludes())
                .containsExactly("textEmbeddings", "content", "text");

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
        assertThat(req.mappings().properties()).containsKeys(
                "title", "text", "content", "digest", "createUsername", "createByName",
                "textEmbeddings", "deleted", "viewCount"
        );

        JsonNode indexJson = toJsonNode(req);
        JsonNode analysis = indexJson.path("settings").path("analysis");
        assertThat(analysis.path("tokenizer").path("cat_unigram_tokenizer").path("min_gram").asInt()).isEqualTo(1);
        assertThat(analysis.path("tokenizer").path("cat_unigram_tokenizer").path("max_gram").asInt()).isEqualTo(1);
        assertThat(analysis.path("tokenizer").path("cat_unigram_tokenizer").path("token_chars").isEmpty()).isTrue();
        assertThat(analysis.path("tokenizer").path("cat_bigram_tokenizer").path("min_gram").asInt()).isEqualTo(2);
        assertThat(analysis.path("tokenizer").path("cat_bigram_tokenizer").path("max_gram").asInt()).isEqualTo(2);
        assertThat(analysis.path("tokenizer").path("cat_bigram_tokenizer").path("token_chars").isEmpty()).isTrue();
        assertThat(analysis.path("analyzer")).hasSize(2);
        assertThat(analysis.path("analyzer").has("cat_unigram_analyzer")).isTrue();
        assertThat(analysis.path("analyzer").has("cat_bigram_analyzer")).isTrue();
        assertThat(analysis.path("normalizer").has("cat_lowercase_normalizer")).isTrue();

        JsonNode propsNode = indexJson.path("mappings").path("properties");
        assertThat(propsNode.path("title").path("fields").path("ngram").path("analyzer").asText())
                .isEqualTo("cat_unigram_analyzer");
        assertThat(propsNode.path("title").path("fields").path("keyword").path("normalizer").asText())
                .isEqualTo("cat_lowercase_normalizer");
        assertThat(propsNode.path("text").path("fields").path("ngram").path("analyzer").asText())
                .isEqualTo("cat_bigram_analyzer");
        assertThat(propsNode.path("content").path("type").asText()).isEqualTo("text");
        assertThat(propsNode.path("content").path("index").asBoolean()).isFalse();
        assertThat(propsNode.path("digest").path("type").asText()).isEqualTo("text");
        assertThat(propsNode.path("digest").path("index").asBoolean()).isFalse();
        assertThat(propsNode.path("createUsername").path("type").asText()).isEqualTo("keyword");
        assertThat(propsNode.path("createUsername").path("normalizer").asText()).isEqualTo("cat_lowercase_normalizer");
        assertThat(propsNode.path("createUsername").path("fields").path("ngram").path("analyzer").asText())
                .isEqualTo("cat_unigram_analyzer");
        assertThat(propsNode.path("createByName").path("analyzer").asText()).isEqualTo("ik_max_word");
        assertThat(propsNode.path("createByName").path("fields").path("keyword").path("ignore_above").asInt())
                .isEqualTo(128);
        assertThat(propsNode.path("createByName").path("fields").path("ngram").path("analyzer").asText())
                .isEqualTo("cat_unigram_analyzer");
        assertThat(propsNode.path("textEmbeddings").path("type").asText()).isEqualTo("knn_vector");
        assertThat(propsNode.path("textEmbeddings").path("dimension").asInt()).isEqualTo(1024);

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

    private static JsonNode toJsonNode(PlainJsonSerializable value) throws Exception {
        JsonpMapper jsonpMapper = new JacksonJsonpMapper();
        StringWriter writer = new StringWriter();
        try (JsonGenerator generator = jsonpMapper.jsonProvider().createGenerator(writer)) {
            value.serialize(generator, jsonpMapper);
        }
        return new ObjectMapper().readTree(writer.toString());
    }

}
