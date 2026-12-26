package com.cat.simple.ai.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.CursorCodec;
import com.cat.common.model.page.CursorQuery;
import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.common.security.model.LoginUser;
import com.cat.common.web.filter.TraceIdFilter;
import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.constant.AiConstants;
import com.cat.simple.ai.enums.ChatMessageStatus;
import com.cat.simple.ai.enums.ChatRole;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.langchain4j.service.AiServicesBuilder;
import com.cat.simple.ai.langchain4j.service.CatAiService;
import com.cat.simple.ai.langchain4j.store.DbMemoryStore;
import com.cat.simple.ai.mapper.ChatMessageMapper;
import com.cat.simple.ai.mapper.ChatSessionMapper;
import com.cat.simple.ai.model.dto.ChatMessageCursorQueryDTO;
import com.cat.simple.ai.model.dto.ChatMessageQueryDTO;
import com.cat.simple.ai.model.dto.ChatRequestDTO;
import com.cat.simple.ai.model.dto.ChatResumeDTO;
import com.cat.simple.ai.model.dto.ChatRetryDTO;
import com.cat.simple.ai.model.dto.ChatStopDTO;
import com.cat.simple.ai.model.entity.AiResolvedModel;
import com.cat.simple.ai.model.entity.ChatMessageDO;
import com.cat.simple.ai.model.entity.ChatSessionDO;
import com.cat.simple.ai.model.entity.QaVectorMessage;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.ChatActiveRunVO;
import com.cat.simple.ai.model.vo.ChatMessageVO;
import com.cat.simple.ai.model.vo.ChatMetaVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
import com.cat.simple.ai.model.vo.ChatStatusVO;
import com.cat.simple.ai.model.vo.ChatStopVO;
import com.cat.simple.ai.mq.QaVectorProducer;
import com.cat.simple.ai.run.ChatRunEvent;
import com.cat.simple.ai.run.InMemoryChatRunStore;
import com.cat.simple.ai.service.AiModelService;
import com.cat.simple.ai.service.AiSystemPromptService;
import com.cat.simple.file.model.vo.FileInfoVO;
import com.cat.simple.file.service.FileService;
import com.cat.simple.support.TestSecuritySupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.invocation.InvocationParameters;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.PartialResponse;
import dev.langchain4j.model.chat.response.PartialResponseContext;
import dev.langchain4j.model.chat.response.PartialThinking;
import dev.langchain4j.model.chat.response.PartialThinkingContext;
import dev.langchain4j.model.chat.response.StreamingHandle;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.TokenStream;
import dev.langchain4j.service.tool.BeforeToolExecution;
import dev.langchain4j.service.tool.ToolExecution;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AiChatServiceImpl 集群预落库、续接、停止、重试与附件单元测试")
class AiChatServiceImplTest {

    @Mock
    private AiModelService aiModelService;
    @Mock
    private AiSystemPromptService aiSystemPromptService;
    @Mock
    private AiServicesBuilder aiServicesBuilder;
    @Mock
    private ChatSessionMapper chatSessionMapper;
    @Mock
    private ChatMessageMapper chatMessageMapper;
    @Mock
    private DbMemoryStore dbMemoryStore;
    @Mock
    private FileService fileService;
    @Mock
    private QaVectorProducer qaVectorProducer;
    @Mock
    private CatAiService catAiService;
    @Mock
    private ScheduledExecutorService sseHeartbeatScheduler;
    @Mock
    private ScheduledFuture<?> scheduledFuture;

    private final ObjectMapper objectMapper = JsonMapper.builder().findAndAddModules().build();
    private InMemoryChatRunStore chatRunStore;
    private AiProperties aiProperties;
    private AiChatServiceImpl aiChatService;

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ChatMessageDO.class);
        TableInfoHelper.initTableInfo(assistant, ChatSessionDO.class);
    }

    @BeforeEach
    void setUp() {
        aiProperties = new AiProperties();
        aiProperties.setRunStreamCoalesceMs(0L); // 单测关闭微批延迟以保证同步确定性
        chatRunStore = new InMemoryChatRunStore();
        lenient().doReturn(scheduledFuture)
                .when(sseHeartbeatScheduler)
                .scheduleAtFixedRate(any(Runnable.class), anyLong(), anyLong(), eq(TimeUnit.MILLISECONDS));
        lenient().doReturn(scheduledFuture)
                .when(sseHeartbeatScheduler)
                .schedule(any(Runnable.class), anyLong(), eq(TimeUnit.MILLISECONDS));
        aiChatService = new AiChatServiceImpl(
                aiModelService,
                aiSystemPromptService,
                aiServicesBuilder,
                chatSessionMapper,
                chatMessageMapper,
                dbMemoryStore,
                chatRunStore,
                fileService,
                qaVectorProducer,
                null,
                aiProperties,
                objectMapper,
                Runnable::run,
                Runnable::run,
                sseHeartbeatScheduler
        );
        TestSecuritySupport.setCurrentUser(
                TestSecuritySupport.user(42, "tester", "测试用户", List.of(), List.of(), false));
    }

    @AfterEach
    void tearDown() {
        TestSecuritySupport.clear();
    }

    @Test
    @DisplayName("同步对话：无 modelId 应回退默认模型，确定性 QA 向量 ID 应等于 ansMessage.messageId")
    void syncChatWithMixedAttachmentsAndDefaultModel() {
        AiResolvedModel resolved = new AiResolvedModel()
                .setId("m-default")
                .setModel("gpt-4o")
                .setVision(true);
        when(aiModelService.resolveDefaultModel(ModelType.CHAT)).thenReturn(resolved);
        when(aiSystemPromptService.findPromptTextOrNull(AiConstants.DEFAULT_SYSTEM_PROMPT_ID)).thenReturn(null);
        when(aiServicesBuilder.makeAiService(resolved, CatAiService.class, null)).thenReturn(catAiService);

        FileInfoVO pdf = new FileInfoVO();
        pdf.setId("f-pdf");
        pdf.setFilename("spec.pdf");
        pdf.setContentType("application/pdf");

        FileInfoVO png = new FileInfoVO();
        png.setId("f-png");
        png.setFilename("chart.png");
        png.setContentType("image/png");

        when(fileService.getAgentFileInfoById("f-pdf")).thenReturn(pdf);
        when(fileService.getAgentFileInfoById("f-png")).thenReturn(png);
        when(fileService.getAgentFileBase64WithoutMimeType("f-png")).thenReturn("aW1hZ2U=");

        AiMessage aiMsg = AiMessage.builder().text("解析完成").thinking("先看图再看PDF").build();
        ChatResponse finalResp = ChatResponse.builder()
                .aiMessage(aiMsg)
                .tokenUsage(new TokenUsage(10, 20, 30))
                .build();
        Result<String> llmResult = Result.<String>builder()
                .content("解析完成")
                .tokenUsage(new TokenUsage(10, 20, 30))
                .finalResponse(finalResp)
                .build();
        AtomicReference<List<ChatActiveRunVO>> activeDuringSync = new AtomicReference<>();
        AtomicReference<InvocationParameters> capturedParams = new AtomicReference<>();
        when(catAiService.chatResult(anyString(), anyString(), anyList(), any(InvocationParameters.class)))
                .thenAnswer(inv -> {
                    // 验证非流式执行期间 activeRuns 能实时查到该活跃任务
                    activeDuringSync.set(aiChatService.activeRuns());
                    capturedParams.set(inv.getArgument(3));
                    return llmResult;
                });

        ChatRequestDTO dto = new ChatRequestDTO()
                .setContent("请帮我分析这份超长的需求规格说明书以及附带图表")
                .setFileIds(List.of("f-pdf", "f-png"))
                .setStream(false);

        MDC.put(TraceIdFilter.MDC_KEY, "trace-sync-42");
        Object raw;
        try {
            raw = aiChatService.chat(dto);
        } finally {
            MDC.remove(TraceIdFilter.MDC_KEY);
        }
        assertThat(capturedParams.get()).isNotNull();
        assertThat(capturedParams.get().<LoginUser>get(AiConstants.INVOCATION_PARAM_LOGIN_USER))
                .isNotNull()
                .extracting(LoginUser::getUserId, LoginUser::getUsername)
                .containsExactly(42, "tester");
        assertThat(capturedParams.get().<String>get(AiConstants.INVOCATION_PARAM_TRACE_ID)).isEqualTo("trace-sync-42");
        assertThat(activeDuringSync.get()).hasSize(1);
        assertThat(activeDuringSync.get().getFirst().getStage()).isEqualTo(AiChatServiceImpl.STAGE_WAITING_MODEL);
        assertThat(aiChatService.activeRuns()).isEmpty();
        assertThat(raw).isInstanceOf(HttpResult.class);
        @SuppressWarnings("unchecked")
        HttpResult<ChatMessageVO> httpResult = (HttpResult<ChatMessageVO>) raw;
        assertThat(httpResult.getData().getRole()).isEqualTo(ChatRole.ASSISTANT.name());
        assertThat(httpResult.getData().getStatus()).isEqualTo(ChatMessageStatus.COMPLETED.name());
        assertThat(httpResult.getData().getContent()).isEqualTo("解析完成");
        assertThat(httpResult.getData().getReasonContent()).isEqualTo("先看图再看PDF");
        assertThat(httpResult.getData().getTokenCount()).isEqualTo(30);
        assertThat(httpResult.getData().getModelId()).isEqualTo("m-default");
        assertThat(httpResult.getData().getRunId()).isNotBlank();

        // 验证非流式完成后也已写入 Stream 终态，供中途刷新的页面无缝续接
        assertThat(chatRunStore.hasStream(httpResult.getData().getRunId())).isTrue();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Content>> contentCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(catAiService).chatResult(anyString(), promptCaptor.capture(), contentCaptor.capture(), any());
        assertThat(promptCaptor.getValue()).contains("spec.pdf").contains("f-pdf");
        assertThat(contentCaptor.getValue()).hasSize(1);
        assertThat(contentCaptor.getValue().getFirst()).isInstanceOf(ImageContent.class);

        ArgumentCaptor<ChatSessionDO> sessionCaptor = ArgumentCaptor.forClass(ChatSessionDO.class);
        verify(chatSessionMapper).insert(sessionCaptor.capture());
        assertThat(sessionCaptor.getValue().getTitle()).endsWith("...");

        ArgumentCaptor<ChatMessageDO> msgCaptor = ArgumentCaptor.forClass(ChatMessageDO.class);
        verify(chatMessageMapper, times(2)).insert(msgCaptor.capture());
        ChatMessageDO savedAsk = msgCaptor.getAllValues().get(0);
        ChatMessageDO savedAns = msgCaptor.getAllValues().get(1);
        assertThat(savedAsk.getRole()).isEqualTo(ChatRole.USER.name());
        assertThat(savedAns.getRole()).isEqualTo(ChatRole.ASSISTANT.name());
        assertThat(savedAns.getParentMessageId()).isEqualTo(savedAsk.getMessageId());
        verify(chatMessageMapper, atLeastOnce()).update(eq(null), any());

        ArgumentCaptor<QaVectorMessage> qaCaptor = ArgumentCaptor.forClass(QaVectorMessage.class);
        verify(qaVectorProducer).send(qaCaptor.capture());
        assertThat(qaCaptor.getValue().getId()).isEqualTo(savedAns.getMessageId());
        assertThat(qaCaptor.getValue().getAnswer()).isEqualTo("解析完成");
        assertThat(qaCaptor.getValue().getCreateBy()).isEqualTo("42");
    }

    @Test
    @DisplayName("同步对话异常：应将预落库占位标记为 FAILED、回滚记忆、释放活跃锁且不投递 QA 向量")
    void syncChatFailureShouldMarkFailedRollbackMemoryAndReleaseLock() {
        AiResolvedModel resolved = new AiResolvedModel().setId("m-1").setModel("gpt-4o").setVision(false);
        when(aiModelService.resolveModelById("m-1")).thenReturn(resolved);
        when(aiServicesBuilder.makeAiService(eq(resolved), eq(CatAiService.class), any())).thenReturn(catAiService);
        when(catAiService.chatResult(anyString(), anyString(), anyList(), any()))
                .thenThrow(new RuntimeException(new HttpTimeoutException("read timeout")));

        assertThatThrownBy(() -> aiChatService.chat(
                new ChatRequestDTO().setModelId("m-1").setContent("同步超时测试").setStream(false)))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("上游模型响应超时");

        verify(chatMessageMapper, times(2)).insert(any(ChatMessageDO.class));
        verify(chatMessageMapper, atLeastOnce()).update(eq(null), any());
        verify(dbMemoryStore).deleteMessages(anyString());
        verify(qaVectorProducer, never()).send(any());
        assertThat(aiChatService.activeRuns()).isEmpty();
    }

    @Test
    @DisplayName("流式对话：预落库 STREAMING 占位，完成更新 COMPLETED 并投递确定性 QA 向量；失败更新 FAILED、回滚记忆且不入 QA 向量库")
    void streamChatPreInsertCompleteAndFailedBranches() {
        AiResolvedModel resolved = new AiResolvedModel().setId("m-1").setModel("r1").setVision(false);
        when(aiModelService.resolveModelById("m-1")).thenReturn(resolved);
        when(aiServicesBuilder.makeAiService(eq(resolved), eq(CatAiService.class), any())).thenReturn(catAiService);

        // 1. 成功分支
        AtomicBoolean okStarted = new AtomicBoolean(false);
        TokenStream completeStream = buildMockTokenStream(true, okStarted);
        when(catAiService.chatStream(anyString(), anyString(), anyList(), any())).thenReturn(completeStream);

        Object res = aiChatService.chat(new ChatRequestDTO().setModelId("m-1").setContent("你好").setStream(true));
        assertThat(res).isInstanceOf(SseEmitter.class);
        assertThat(okStarted.get()).isTrue();
        verify(chatSessionMapper).insert(any(ChatSessionDO.class));

        ArgumentCaptor<ChatMessageDO> insertCaptor = ArgumentCaptor.forClass(ChatMessageDO.class);
        verify(chatMessageMapper, times(2)).insert(insertCaptor.capture());
        ChatMessageDO preInsertedAns = insertCaptor.getAllValues().get(1);
        assertThat(preInsertedAns.getRole()).isEqualTo(ChatRole.ASSISTANT.name());
        assertThat(preInsertedAns.getRunId()).isNotBlank();
        assertThat(preInsertedAns.getModelId()).isEqualTo("m-1");
        verify(chatMessageMapper, atLeastOnce()).update(eq(null), any());

        ArgumentCaptor<QaVectorMessage> qaCaptor = ArgumentCaptor.forClass(QaVectorMessage.class);
        verify(qaVectorProducer, times(1)).send(qaCaptor.capture());
        assertThat(qaCaptor.getValue().getId()).isEqualTo(preInsertedAns.getMessageId());
        assertThat(aiChatService.activeRuns()).isEmpty();

        // 2. 失败分支：新会话失败保留 FAILED 记录，回滚清理新会话记忆，且绝不入 QA 向量库
        AtomicBoolean errStarted = new AtomicBoolean(false);
        TokenStream errorStream = buildMockTokenStream(false, errStarted);
        when(catAiService.chatStream(anyString(), anyString(), anyList(), any())).thenReturn(errorStream);
        Object errRes = aiChatService.chat(new ChatRequestDTO().setModelId("m-1").setContent("触发异常").setStream(true));
        assertThat(errRes).isInstanceOf(SseEmitter.class);
        assertThat(errStarted.get()).isTrue();

        // QA 向量发送总次数仍应为 1（失败分支不投递）
        verify(qaVectorProducer, times(1)).send(any(QaVectorMessage.class));
        verify(dbMemoryStore).deleteMessages(anyString());
        assertThat(aiChatService.activeRuns()).isEmpty();

        assertThat(aiChatService.resolveStreamErrorMessage(new BaseBusinessException("模型余额不足")))
                .isEqualTo("模型余额不足");
        assertThat(aiChatService.resolveStreamErrorMessage(new RuntimeException(new HttpTimeoutException("read timed out"))))
                .isEqualTo("上游模型响应超时，请稍后重试");
        assertThat(aiChatService.resolveStreamErrorMessage(new SocketTimeoutException("Read timed out")))
                .isEqualTo("上游模型响应超时，请稍后重试");
        assertThat(aiChatService.resolveStreamErrorMessage(new IllegalStateException("internal sql error")))
                .isEqualTo("AI 服务响应异常，请稍后重试");
    }

    @Test
    @DisplayName("流式对话：应正确序列化 meta(含 title/runId/isNewSession) 与 status，工具执行推送进度且已有会话失败回滚记忆快照")
    void streamChatMetaStatusAndExistingSessionMemoryRollback() throws Exception {
        String metaJson = objectMapper.writeValueAsString(new ChatMetaVO()
                .setSessionId("s-meta").setAskMessageId("u-meta").setMessageId("m-meta")
                .setRunId("r-meta").setNewSession(true).setTitle("标题"));
        assertThat(metaJson)
                .contains("\"sessionId\":\"s-meta\"")
                .contains("\"askMessageId\":\"u-meta\"")
                .contains("\"runId\":\"r-meta\"")
                .contains("\"title\":\"标题\"")
                .contains("\"isNewSession\":true")
                .doesNotContain("\"newSession\"");

        String statusJson = objectMapper.writeValueAsString(new ChatStatusVO()
                .setStage("PARSING_FILE").setMessage("正在解析文档 report.pdf…").setDetail("report.pdf"));
        assertThat(statusJson).contains("\"stage\":\"PARSING_FILE\"").contains("\"detail\":\"report.pdf\"");

        ChatSessionDO existingSession = new ChatSessionDO()
                .setId(7).setSessionId("sess-existing").setUserId("42").setTitle("已有会话");
        when(chatSessionMapper.selectOne(any())).thenReturn(existingSession);

        List<ChatMessage> previousMemory = List.of(UserMessage.from("历史问题"), AiMessage.from("历史回答"));
        when(dbMemoryStore.getMessages("sess-existing")).thenReturn(previousMemory);

        FileInfoVO pdf = new FileInfoVO();
        pdf.setId("file-pdf-1");
        pdf.setFilename("report.pdf");
        pdf.setContentType("application/pdf");
        when(fileService.getAgentFileInfoById("file-pdf-1")).thenReturn(pdf);

        AiResolvedModel resolved = new AiResolvedModel().setId("m-1").setModel("gpt-4o").setVision(false);
        when(aiModelService.resolveModelById("m-1")).thenReturn(resolved);
        when(aiServicesBuilder.makeAiService(eq(resolved), eq(CatAiService.class), any())).thenReturn(catAiService);

        TokenStream stream = mock(TokenStream.class);
        AtomicReference<Consumer<BeforeToolExecution>> beforeToolRef = new AtomicReference<>();
        AtomicReference<Consumer<ToolExecution>> onToolRef = new AtomicReference<>();
        AtomicReference<Consumer<Throwable>> onErrorRef = new AtomicReference<>();
        when(stream.beforeToolExecution(any())).thenAnswer(inv -> {
            beforeToolRef.set(inv.getArgument(0));
            return stream;
        });
        when(stream.onToolExecuted(any())).thenAnswer(inv -> {
            onToolRef.set(inv.getArgument(0));
            return stream;
        });
        when(stream.onPartialResponseWithContext(any())).thenReturn(stream);
        when(stream.onPartialThinkingWithContext(any())).thenReturn(stream);
        when(stream.onCompleteResponse(any())).thenReturn(stream);
        when(stream.onError(any())).thenAnswer(inv -> {
            onErrorRef.set(inv.getArgument(0));
            return stream;
        });
        doAnswer(inv -> {
            ToolExecutionRequest toolReq = ToolExecutionRequest.builder()
                    .name("parseToMarkdown")
                    .arguments("{\"fileId\":\"file-pdf-1\"}")
                    .build();
            beforeToolRef.get().accept(BeforeToolExecution.builder().request(toolReq).build());
            onToolRef.get().accept(ToolExecution.builder().request(toolReq).result("markdown").build());
            onErrorRef.get().accept(new HttpTimeoutException("upstream read timeout"));
            return null;
        }).when(stream).start();
        when(catAiService.chatStream(eq("sess-existing"), anyString(), anyList(), any())).thenReturn(stream);

        ChatRequestDTO dto = new ChatRequestDTO()
                .setModelId("m-1")
                .setSessionId("sess-existing")
                .setContent("分析一下报告")
                .setFileIds(List.of("file-pdf-1"))
                .setStream(true);
        assertThat(aiChatService.chat(dto)).isInstanceOf(SseEmitter.class);

        verify(dbMemoryStore).updateMessages(eq("sess-existing"), anyList());
        verify(qaVectorProducer, never()).send(any());
    }

    @Test
    @DisplayName("并发控制：同会话进行中应拒绝再次发起；活跃会话列表应水合 generating 标记")
    void shouldRejectConcurrentSameSessionAndHydrateGeneratingFlag() {
        ChatSessionDO existing = new ChatSessionDO()
                .setId(1).setSessionId("s-busy").setUserId("42").setTitle("忙碌会话");
        ChatSessionDO idle = new ChatSessionDO()
                .setId(2).setSessionId("s-idle").setUserId("42").setTitle("空闲会话");

        ChatActiveRunVO activeSummary = new ChatActiveRunVO()
                .setSessionId("s-busy").setRunId("r-busy").setMessageId("m-busy").setTitle("忙碌会话");
        assertThat(chatRunStore.tryAcquireSessionRun(
                "s-busy", "42", activeSummary, "node-a", 3, Duration.ofSeconds(45))).isTrue();

        when(chatSessionMapper.selectOne(any())).thenReturn(existing);
        assertThatThrownBy(() -> aiChatService.chat(new ChatRequestDTO()
                .setSessionId("s-busy").setContent("重复发消息").setStream(true)))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("正在生成中");

        Page<ChatSessionDO> sessionPage = new Page<>(1, 10, 2);
        sessionPage.setRecords(List.of(existing, idle));
        when(chatSessionMapper.selectPage(any(), any())).thenReturn(sessionPage);

        PageResult<ChatSessionVO> pageResult = aiChatService.sessions(new PageQuery(10, 1, null));
        assertThat(pageResult.getRecords()).extracting(ChatSessionVO::getSessionId, ChatSessionVO::getGenerating)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("s-busy", true),
                        org.assertj.core.groups.Tuple.tuple("s-idle", false)
                );
        assertThat(aiChatService.activeRuns()).hasSize(1);
    }

    @Test
    @DisplayName("主动 Stop（口径 1-A）：应广播取消上游 StreamingHandle、删除预插问答与空新会话、回滚记忆且竞态 resume 返回 stopped")
    void stopChatShouldCancelUpstreamDeleteEmptySessionAndRollbackMemory() {
        // 使用独立后台消费线程避免阻塞主测试线程
        AiChatServiceImpl asyncService = new AiChatServiceImpl(
                aiModelService, aiSystemPromptService, aiServicesBuilder,
                chatSessionMapper, chatMessageMapper, dbMemoryStore, chatRunStore,
                fileService, qaVectorProducer, null, aiProperties, objectMapper,
                Runnable::run, r -> {}, sseHeartbeatScheduler
        );

        AiResolvedModel resolved = new AiResolvedModel().setId("m-1").setModel("r1").setVision(false);
        when(aiModelService.resolveModelById("m-1")).thenReturn(resolved);
        when(aiServicesBuilder.makeAiService(eq(resolved), eq(CatAiService.class), any())).thenReturn(catAiService);

        StreamingHandle handle = mock(StreamingHandle.class);
        when(handle.isCancelled()).thenReturn(false);

        TokenStream stream = mock(TokenStream.class);
        AtomicReference<BiConsumer<PartialResponse, PartialResponseContext>> onPartialRef = new AtomicReference<>();
        when(stream.beforeToolExecution(any())).thenReturn(stream);
        when(stream.onToolExecuted(any())).thenReturn(stream);
        when(stream.onPartialResponseWithContext(any())).thenAnswer(inv -> {
            onPartialRef.set(inv.getArgument(0));
            return stream;
        });
        when(stream.onPartialThinkingWithContext(any())).thenReturn(stream);
        when(stream.onCompleteResponse(any())).thenReturn(stream);
        when(stream.onError(any())).thenReturn(stream);
        when(catAiService.chatStream(anyString(), anyString(), anyList(), any())).thenReturn(stream);

        asyncService.chat(new ChatRequestDTO().setModelId("m-1").setContent("新会话第一句").setStream(true));

        ArgumentCaptor<ChatMessageDO> msgCaptor = ArgumentCaptor.forClass(ChatMessageDO.class);
        verify(chatMessageMapper, times(2)).insert(msgCaptor.capture());
        ChatMessageDO askMsg = msgCaptor.getAllValues().get(0);
        ChatMessageDO ansMsg = msgCaptor.getAllValues().get(1);
        String sessionId = ansMsg.getSessionId();
        String runId = ansMsg.getRunId();

        // 首包到达注册 StreamingHandle
        onPartialRef.get().accept(new PartialResponse("半截输出"), new PartialResponseContext(handle));

        // 模拟前端调用 POST /ai/completions/chat/stop（新会话删完剩余消息为 0 -> sessionDeleted=true）
        ChatSessionDO persistedSession = new ChatSessionDO().setSessionId(sessionId).setUserId("42").setTitle("新会话第一句");
        when(chatSessionMapper.selectOne(any())).thenReturn(persistedSession);
        when(chatMessageMapper.selectOne(any())).thenReturn(ansMsg);
        when(chatMessageMapper.selectCount(any())).thenReturn(0L);

        ChatStopVO stopVO = asyncService.stopChat(new ChatStopDTO().setSessionId(sessionId).setRunId(runId));
        assertThat(stopVO.isStopped()).isTrue();
        assertThat(stopVO.isSessionDeleted()).isTrue();
        assertThat(stopVO.getMessageId()).isEqualTo(ansMsg.getMessageId());
        assertThat(stopVO.getParentMessageId()).isEqualTo(askMsg.getMessageId());

        verify(handle).cancel();
        verify(chatMessageMapper, times(2)).delete(any());
        verify(chatSessionMapper).delete(any());
        verify(dbMemoryStore).deleteMessages(sessionId);
        verify(qaVectorProducer, never()).send(any());
        assertThat(chatRunStore.getActiveRunId(sessionId)).isNull();

        // 模拟另一标签页在空会话刚被删后竞态调 resume -> 命中 stopped 短标记，不报错且返回 SseEmitter
        when(chatSessionMapper.selectOne(any())).thenReturn(null);
        SseEmitter stoppedResume = asyncService.resumeChat(new ChatResumeDTO().setSessionId(sessionId).setRunId(runId));
        assertThat(stoppedResume).isNotNull();
    }

    @Test
    @DisplayName("续接 resumeChat：运行中支持增量回放，已完成支持尾部/finished 单帧，租约过期自动接管收口僵尸任务")
    void resumeChatShouldHandleStreamingCompletedAndZombieLeaseTakeover() {
        ChatSessionDO session = new ChatSessionDO().setSessionId("s-1").setUserId("42").setTitle("会话1");
        when(chatSessionMapper.selectOne(any())).thenReturn(session);

        // 1. 僵尸任务：DB=STREAMING 但 Redis 租约已过期 -> 自动收口 FAILED
        ChatMessageDO zombieAns = new ChatMessageDO()
                .setId(10).setSessionId("s-1").setMessageId("m-zombie").setRole(ChatRole.ASSISTANT.name())
                .setStatus(ChatMessageStatus.STREAMING.name()).setRunId("r-zombie");
        chatRunStore.saveMemorySnapshot("r-zombie", inMemorySnapshotJson("旧问", "旧答"));
        when(chatMessageMapper.selectOne(any())).thenReturn(zombieAns);

        SseEmitter zombieEmitter = aiChatService.resumeChat(new ChatResumeDTO().setSessionId("s-1").setRunId("r-zombie"));
        assertThat(zombieEmitter).isNotNull();
        verify(chatMessageMapper).update(eq(null), any());
        verify(dbMemoryStore).updateMessages(eq("s-1"), anyList());

        // 2. 竞态已完成（有 lastEventId 且尾部超过单批 50 帧，应循环排空不截断）
        ChatMessageDO completedAns = new ChatMessageDO()
                .setId(11).setSessionId("s-1").setMessageId("m-done").setRole(ChatRole.ASSISTANT.name())
                .setStatus(ChatMessageStatus.COMPLETED.name()).setRunId("r-done").setContent("完整内容");
        String id1 = chatRunStore.appendEvent("r-done", ChatRunEvent.content("前半段"));
        for (int i = 0; i < 60; i++) {
            chatRunStore.appendEvent("r-done", ChatRunEvent.content("块" + i));
        }
        chatRunStore.appendEvent("r-done", ChatRunEvent.done());
        when(chatMessageMapper.selectOne(any())).thenReturn(completedAns);

        SseEmitter tailEmitter = aiChatService.resumeChat(
                new ChatResumeDTO().setSessionId("s-1").setRunId("r-done").setLastEventId(id1));
        assertThat(tailEmitter).isNotNull();

        // 3. 竞态已完成（Stream 已过期 -> event: finished + [DONE]）
        chatRunStore.expireStreamForTest("r-done");
        SseEmitter finishedEmitter = aiChatService.resumeChat(
                new ChatResumeDTO().setSessionId("s-1").setRunId("r-done"));
        assertThat(finishedEmitter).isNotNull();
    }

    @Test
    @DisplayName("失败重试 retryChat：仅允许重试会话末尾 FAILED 消息，支持切换模型，非末尾或非 FAILED 应拒绝")
    void retryChatShouldOnlyRetryLatestFailedMessageAndAllowModelSwitch() {
        ChatSessionDO session = new ChatSessionDO().setId(1).setSessionId("s-retry").setUserId("42").setTitle("重试会话");
        when(chatSessionMapper.selectOne(any())).thenReturn(session);

        // 1. 末尾为 COMPLETED -> 拒绝重试
        ChatMessageDO completedLatest = new ChatMessageDO()
                .setId(20).setSessionId("s-retry").setMessageId("m-ok")
                .setRole(ChatRole.ASSISTANT.name()).setStatus(ChatMessageStatus.COMPLETED.name());
        when(chatMessageMapper.selectOne(any())).thenReturn(null, completedLatest);
        assertThatThrownBy(() -> aiChatService.retryChat(
                new ChatRetryDTO().setSessionId("s-retry").setMessageId("m-ok")))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("仅支持重试当前会话最新一条失败消息");

        // 2. 末尾为 FAILED -> 允许切换新模型重试并复用原 USER 提问
        ChatMessageDO failedLatest = new ChatMessageDO()
                .setId(21).setSessionId("s-retry").setMessageId("m-fail")
                .setParentMessageId("u-orig").setModelId("m-old")
                .setRole(ChatRole.ASSISTANT.name()).setStatus(ChatMessageStatus.FAILED.name())
                .setErrorMsg("上游超时");
        ChatMessageDO origAsk = new ChatMessageDO()
                .setId(20).setSessionId("s-retry").setMessageId("u-orig")
                .setRole(ChatRole.USER.name()).setContent("原始问题").setStatus(ChatMessageStatus.COMPLETED.name());

        when(chatMessageMapper.selectOne(any())).thenReturn(null, failedLatest, origAsk);
        AiResolvedModel newModel = new AiResolvedModel().setId("m-new").setModel("gpt-4.1").setVision(false);
        when(aiModelService.resolveModelById("m-new")).thenReturn(newModel);
        when(aiServicesBuilder.makeAiService(eq(newModel), eq(CatAiService.class), any())).thenReturn(catAiService);

        AtomicBoolean started = new AtomicBoolean(false);
        TokenStream retryStream = buildMockTokenStream(true, started);
        ArgumentCaptor<InvocationParameters> retryParamsCaptor = ArgumentCaptor.forClass(InvocationParameters.class);
        when(catAiService.chatStream(eq("s-retry"), eq("原始问题"), anyList(), retryParamsCaptor.capture()))
                .thenReturn(retryStream);

        Object retryRes = aiChatService.retryChat(new ChatRetryDTO()
                .setSessionId("s-retry").setMessageId("m-fail").setModelId("m-new").setStream(true));
        assertThat(retryRes).isInstanceOf(SseEmitter.class);
        assertThat(started.get()).isTrue();
        assertThat(retryParamsCaptor.getValue().<LoginUser>get(AiConstants.INVOCATION_PARAM_LOGIN_USER))
                .isNotNull()
                .extracting(LoginUser::getUserId, LoginUser::getUsername)
                .containsExactly(42, "tester");
        // 重试不重复 insert 新消息，只 update 原 FAILED 占位
        verify(chatMessageMapper, never()).insert(any(ChatMessageDO.class));
        verify(chatMessageMapper, atLeastOnce()).update(eq(null), any());

        ArgumentCaptor<QaVectorMessage> qaCaptor = ArgumentCaptor.forClass(QaVectorMessage.class);
        verify(qaVectorProducer).send(qaCaptor.capture());
        assertThat(qaCaptor.getValue().getId()).isEqualTo("m-fail");
        assertThat(qaCaptor.getValue().getQuestionMessageId()).isEqualTo("u-orig");
    }

    @Test
    @DisplayName("流式对话异步回调线程应透传请求 MDC traceId 并在回调结束后还原现场")
    void streamChatShouldPropagateAndRestoreMdcTraceIdAcrossThreads() throws Exception {
        AiResolvedModel resolved = new AiResolvedModel().setId("m-1").setModel("r1").setVision(false);
        when(aiModelService.resolveModelById("m-1")).thenReturn(resolved);
        when(aiServicesBuilder.makeAiService(eq(resolved), eq(CatAiService.class), any())).thenReturn(catAiService);

        AtomicReference<String> observedTraceIdInMq = new AtomicReference<>();
        doAnswer(inv -> {
            observedTraceIdInMq.set(MDC.get(TraceIdFilter.MDC_KEY));
            return null;
        }).when(qaVectorProducer).send(any(QaVectorMessage.class));

        AtomicReference<String> workerMdcAfterCallback = new AtomicReference<>("unset");
        TokenStream asyncStream = mock(TokenStream.class);
        AtomicReference<Consumer<ChatResponse>> onComplete = new AtomicReference<>();
        when(asyncStream.beforeToolExecution(any())).thenReturn(asyncStream);
        when(asyncStream.onToolExecuted(any())).thenReturn(asyncStream);
        when(asyncStream.onPartialResponseWithContext(any())).thenReturn(asyncStream);
        when(asyncStream.onPartialThinkingWithContext(any())).thenReturn(asyncStream);
        when(asyncStream.onError(any())).thenReturn(asyncStream);
        when(asyncStream.onCompleteResponse(any())).thenAnswer(inv -> {
            onComplete.set(inv.getArgument(0));
            return asyncStream;
        });
        doAnswer(inv -> {
            Thread worker = new Thread(() -> {
                MDC.put(TraceIdFilter.MDC_KEY, "worker-prev-trace");
                try {
                    ChatResponse resp = ChatResponse.builder()
                            .aiMessage(AiMessage.builder().text("异步回答").build())
                            .tokenUsage(new TokenUsage(1, 2, 3))
                            .build();
                    onComplete.get().accept(resp);
                    workerMdcAfterCallback.set(MDC.get(TraceIdFilter.MDC_KEY));
                } finally {
                    MDC.clear();
                }
            });
            worker.start();
            worker.join();
            return null;
        }).when(asyncStream).start();
        when(catAiService.chatStream(anyString(), anyString(), anyList(), any())).thenReturn(asyncStream);

        MDC.put(TraceIdFilter.MDC_KEY, "sse-req-trace-999");
        try {
            Object res = aiChatService.chat(new ChatRequestDTO().setModelId("m-1").setContent("测试透传").setStream(true));
            assertThat(res).isInstanceOf(SseEmitter.class);
        } finally {
            MDC.clear();
        }

        assertThat(observedTraceIdInMq.get()).isEqualTo("sse-req-trace-999");
        assertThat(workerMdcAfterCallback.get()).isEqualTo("worker-prev-trace");
    }

    @Test
    @DisplayName("会话分页/游标分页、消息分页/游标分页（倒序截断并反转）、模型列表与附件上传下载校验应符合预期")
    void sessionsMessagesModelsAndFileTransfer() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 20, 21, 0, 0);
        ChatSessionDO session = new ChatSessionDO()
                .setId(2).setSessionId("s-2").setUserId("42").setTitle("对话2").setUpdateTime(now);
        ChatSessionDO olderSession = new ChatSessionDO()
                .setId(1).setSessionId("s-1").setUserId("42").setTitle("对话1").setUpdateTime(now.minusMinutes(5));
        Page<ChatSessionDO> sessionPage = new Page<>(1, 10, 1);
        sessionPage.setRecords(List.of(session));
        when(chatSessionMapper.selectPage(any(), any())).thenReturn(sessionPage);

        PageResult<ChatSessionVO> sessions = aiChatService.sessions(new PageQuery(10, 1, "对话"));
        assertThat(sessions.getTotal()).isEqualTo(1);
        assertThat(sessions.getRecords()).hasSize(1);
        assertThat(sessions.getRecords().getFirst().getTitle()).isEqualTo("对话2");
        assertThat(sessions.getRecords().getFirst().getGenerating()).isFalse();

        Page<ChatSessionDO> sessionCursorPage = new Page<>(1, 2, false);
        sessionCursorPage.setRecords(List.of(session, olderSession));
        when(chatSessionMapper.selectPage(any(), any())).thenReturn(sessionCursorPage);

        CursorResult<ChatSessionVO> sessionCursor = aiChatService.sessionsCursorPage(
                new CursorQuery().setSize(1).setSearch("对话"));
        assertThat(sessionCursor.isHasMore()).isTrue();
        assertThat(sessionCursor.getRecords()).extracting(ChatSessionVO::getId).containsExactly(2);
        CursorCodec.TimeIdCursor decodedSessionCursor = CursorCodec.decodeTimeAndIntId(sessionCursor.getNextCursor());
        assertThat(decodedSessionCursor.id()).isEqualTo(2);
        assertThat(decodedSessionCursor.time()).isEqualTo(now);

        assertThatThrownBy(() -> aiChatService.messages(null)).isInstanceOf(BaseBusinessException.class);
        assertThatThrownBy(() -> aiChatService.messagesCursorPage(null)).isInstanceOf(BaseBusinessException.class);
        assertThatThrownBy(() -> aiChatService.messagesCursorPage(new ChatMessageCursorQueryDTO().setSessionId(" ")))
                .isInstanceOf(BaseBusinessException.class);
        when(chatSessionMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> aiChatService.messages(new ChatMessageQueryDTO().setSessionId("s-bad")))
                .isInstanceOf(BaseBusinessException.class);
        assertThatThrownBy(() -> aiChatService.messagesCursorPage(new ChatMessageCursorQueryDTO().setSessionId("s-bad")))
                .isInstanceOf(BaseBusinessException.class);

        when(chatSessionMapper.selectOne(any())).thenReturn(session);
        ChatMessageDO m30 = new ChatMessageDO().setId(30).setMessageId("msg-30").setSessionId("s-2")
                .setRole(ChatRole.ASSISTANT.name()).setStatus(ChatMessageStatus.COMPLETED.name()).setContent("最新回复");
        ChatMessageDO m29 = new ChatMessageDO().setId(29).setMessageId("msg-29").setSessionId("s-2")
                .setRole(ChatRole.USER.name()).setStatus(ChatMessageStatus.COMPLETED.name()).setContent("最新提问");
        ChatMessageDO m28 = new ChatMessageDO().setId(28).setMessageId("msg-28").setSessionId("s-2")
                .setRole(ChatRole.ASSISTANT.name()).setStatus(ChatMessageStatus.COMPLETED.name()).setContent("上一轮回复");
        Page<ChatMessageDO> msgOffsetPage = new Page<>(1, 2, 10);
        msgOffsetPage.setRecords(List.of(m30, m29));
        when(chatMessageMapper.selectPage(any(), any())).thenReturn(msgOffsetPage);

        ChatMessageQueryDTO msgPageQuery = new ChatMessageQueryDTO().setSessionId("s-2");
        msgPageQuery.setCurrent(1);
        msgPageQuery.setSize(2);
        PageResult<ChatMessageVO> msgPageResult = aiChatService.messages(msgPageQuery);
        assertThat(msgPageResult.getTotal()).isEqualTo(10);
        assertThat(msgPageResult.getRecords()).extracting(ChatMessageVO::getId).containsExactly(29, 30);

        Page<ChatMessageDO> firstMsgPage = new Page<>(1, 3, false);
        firstMsgPage.setRecords(List.of(m30, m29, m28));
        when(chatMessageMapper.selectPage(any(), any())).thenReturn(firstMsgPage);

        ChatMessageCursorQueryDTO firstCursorQuery = new ChatMessageCursorQueryDTO().setSessionId("s-2");
        firstCursorQuery.setSize(2);
        CursorResult<ChatMessageVO> firstResult = aiChatService.messagesCursorPage(firstCursorQuery);
        assertThat(firstResult.isHasMore()).isTrue();
        assertThat(CursorCodec.decodeIntId(firstResult.getNextCursor())).isEqualTo(29);
        assertThat(firstResult.getRecords()).extracting(ChatMessageVO::getId).containsExactly(29, 30);

        AiModelVO modelVO = new AiModelVO();
        modelVO.setId("m-1");
        when(aiModelService.listByType(ModelType.CHAT)).thenReturn(List.of(modelVO));
        assertThat(aiChatService.chatModels()).hasSize(1);

        MockMultipartFile validPng = new MockMultipartFile("uploadFile", "a.png", "image/png", new byte[]{1, 2});
        FileInfoVO uploaded = new FileInfoVO();
        uploaded.setId("f-1");
        when(fileService.uploadAgentFile(validPng)).thenReturn(uploaded);
        assertThat(aiChatService.fileUpload(validPng).getId()).isEqualTo("f-1");

        MockMultipartFile badExe = new MockMultipartFile("uploadFile", "a.exe", "application/x-msdownload", new byte[]{1});
        assertThatThrownBy(() -> aiChatService.fileUpload(badExe))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("不在解析范围内");

        MockHttpServletRequest req = new MockHttpServletRequest();
        MockHttpServletResponse resp = new MockHttpServletResponse();
        aiChatService.fileDownload("f-1", req, resp);
        verify(fileService).downloadAgentFile("f-1", req, resp);
    }

    private String inMemorySnapshotJson(String q, String a) {
        return dev.langchain4j.data.message.ChatMessageSerializer.messagesToJson(
                List.of(UserMessage.from(q), AiMessage.from(a)));
    }

    private TokenStream buildMockTokenStream(boolean succeed, AtomicBoolean startedFlag) {
        TokenStream stream = mock(TokenStream.class);
        AtomicReference<Consumer<ChatResponse>> onComplete = new AtomicReference<>();
        AtomicReference<BiConsumer<PartialResponse, PartialResponseContext>> onPartial = new AtomicReference<>();
        AtomicReference<BiConsumer<PartialThinking, PartialThinkingContext>> onThinking = new AtomicReference<>();
        AtomicReference<Consumer<Throwable>> onError = new AtomicReference<>();

        when(stream.beforeToolExecution(any())).thenReturn(stream);
        when(stream.onToolExecuted(any())).thenReturn(stream);
        when(stream.onPartialResponseWithContext(any())).thenAnswer(inv -> {
            onPartial.set(inv.getArgument(0));
            return stream;
        });
        when(stream.onPartialThinkingWithContext(any())).thenAnswer(inv -> {
            onThinking.set(inv.getArgument(0));
            return stream;
        });
        when(stream.onCompleteResponse(any())).thenAnswer(inv -> {
            onComplete.set(inv.getArgument(0));
            return stream;
        });
        when(stream.onError(any())).thenAnswer(inv -> {
            onError.set(inv.getArgument(0));
            return stream;
        });
        doAnswer(inv -> {
            startedFlag.set(true);
            if (succeed) {
                if (onThinking.get() != null) {
                    onThinking.get().accept(new PartialThinking("思考片段"), mock(PartialThinkingContext.class));
                }
                if (onPartial.get() != null) {
                    onPartial.get().accept(new PartialResponse("回答片段"), mock(PartialResponseContext.class));
                }
                if (onComplete.get() != null) {
                    ChatResponse resp = ChatResponse.builder()
                            .aiMessage(AiMessage.builder().text("完整回答").thinking("完整思考").build())
                            .tokenUsage(new TokenUsage(5, 8, 13))
                            .build();
                    onComplete.get().accept(resp);
                }
            } else if (onError.get() != null) {
                onError.get().accept(new IllegalStateException("上游模型连接中断"));
            }
            return null;
        }).when(stream).start();
        return stream;
    }

}
