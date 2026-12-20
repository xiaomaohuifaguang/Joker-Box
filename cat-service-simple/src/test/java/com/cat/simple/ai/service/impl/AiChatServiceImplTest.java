package com.cat.simple.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.CursorCodec;
import com.cat.common.model.page.CursorQuery;
import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.common.web.filter.TraceIdFilter;
import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.constant.AiConstants;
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
import com.cat.simple.ai.model.entity.AiResolvedModel;
import com.cat.simple.ai.model.entity.ChatMessageDO;
import com.cat.simple.ai.model.entity.ChatSessionDO;
import com.cat.simple.ai.model.entity.QaVectorMessage;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.ChatMessageVO;
import com.cat.simple.ai.model.vo.ChatMetaVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
import com.cat.simple.ai.model.vo.ChatStatusVO;
import com.cat.simple.ai.mq.QaVectorProducer;
import com.cat.simple.ai.service.AiModelService;
import com.cat.simple.ai.service.AiSystemPromptService;
import com.cat.simple.file.model.vo.FileInfoVO;
import com.cat.simple.file.service.FileService;
import com.cat.simple.support.TestSecuritySupport;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AiChatServiceImpl 对话与附件单元测试")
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
    private ScheduledFuture<?> heartbeatFuture;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private AiChatServiceImpl aiChatService;

    @BeforeEach
    void setUp() {
        AiProperties props = new AiProperties();
        lenient().doReturn(heartbeatFuture)
                .when(sseHeartbeatScheduler)
                .scheduleAtFixedRate(any(Runnable.class), anyLong(), anyLong(), eq(TimeUnit.MILLISECONDS));
        aiChatService = new AiChatServiceImpl(
                aiModelService,
                aiSystemPromptService,
                aiServicesBuilder,
                chatSessionMapper,
                chatMessageMapper,
                dbMemoryStore,
                fileService,
                qaVectorProducer,
                null,
                props,
                objectMapper,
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
    @DisplayName("同步对话：无 modelId 应回退默认模型，混合文档与图片附件均应正确装配并设置 ASSISTANT 角色")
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
        when(catAiService.chatResult(anyString(), anyString(), anyList(), any(InvocationParameters.class)))
                .thenReturn(llmResult);

        ChatRequestDTO dto = new ChatRequestDTO()
                .setContent("请帮我分析这份超长的需求规格说明书以及附带图表")
                .setFileIds(List.of("f-pdf", "f-png"))
                .setStream(false);

        Object raw = aiChatService.chat(dto);
        assertThat(raw).isInstanceOf(HttpResult.class);
        @SuppressWarnings("unchecked")
        HttpResult<ChatMessageVO> httpResult = (HttpResult<ChatMessageVO>) raw;
        assertThat(httpResult.getData().getRole()).isEqualTo(ChatRole.ASSISTANT.name());
        assertThat(httpResult.getData().getContent()).isEqualTo("解析完成");
        assertThat(httpResult.getData().getReasonContent()).isEqualTo("先看图再看PDF");
        assertThat(httpResult.getData().getTokenCount()).isEqualTo(30);

        // 验证图片未被 PDF 的 continue 跳过，且文档提示已附加
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Content>> contentCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(catAiService).chatResult(anyString(), promptCaptor.capture(), contentCaptor.capture(), any());
        assertThat(promptCaptor.getValue()).contains("spec.pdf").contains("f-pdf");
        assertThat(contentCaptor.getValue()).hasSize(1);
        assertThat(contentCaptor.getValue().getFirst()).isInstanceOf(ImageContent.class);

        // 验证新会话标题截断 + 两条消息落库 + QA 向量消息投递
        ArgumentCaptor<ChatSessionDO> sessionCaptor = ArgumentCaptor.forClass(ChatSessionDO.class);
        verify(chatSessionMapper).insert(sessionCaptor.capture());
        assertThat(sessionCaptor.getValue().getTitle()).endsWith("...");

        ArgumentCaptor<ChatMessageDO> msgCaptor = ArgumentCaptor.forClass(ChatMessageDO.class);
        verify(chatMessageMapper, times(2)).insert(msgCaptor.capture());
        assertThat(msgCaptor.getAllValues().get(0).getRole()).isEqualTo(ChatRole.USER.name());
        assertThat(msgCaptor.getAllValues().get(1).getRole()).isEqualTo(ChatRole.ASSISTANT.name());

        ArgumentCaptor<QaVectorMessage> qaCaptor = ArgumentCaptor.forClass(QaVectorMessage.class);
        verify(qaVectorProducer).send(qaCaptor.capture());
        assertThat(qaCaptor.getValue().getAnswer()).isEqualTo("解析完成");
        assertThat(qaCaptor.getValue().getCreateBy()).isEqualTo("42");
    }

    @Test
    @DisplayName("同步对话：续聊已有会话应刷新 updateTime，不存在的会话应抛业务异常")
    void syncChatExistingSessionAndInvalidSession() {
        ChatRequestDTO missingReq = new ChatRequestDTO().setSessionId("not-exist").setContent("你好");
        when(chatSessionMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> aiChatService.chat(missingReq))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("会话 ID 无效");

        ChatSessionDO existing = new ChatSessionDO()
                .setId(9)
                .setSessionId("sess-1")
                .setUserId("42")
                .setTitle("老会话");
        when(chatSessionMapper.selectOne(any())).thenReturn(existing);
        AiResolvedModel resolved = new AiResolvedModel().setId("m-1").setModel("deepseek-chat").setVision(false);
        when(aiModelService.resolveModelById("m-1")).thenReturn(resolved);
        when(aiSystemPromptService.findPromptTextOrNull(AiConstants.DEFAULT_SYSTEM_PROMPT_ID)).thenReturn("系统指令");
        when(aiServicesBuilder.makeAiService(resolved, CatAiService.class, "系统指令")).thenReturn(catAiService);
        when(catAiService.chatResult(eq("sess-1"), eq("继续"), anyList(), any()))
                .thenReturn(Result.<String>builder().content("好的").build());

        ChatRequestDTO req = new ChatRequestDTO().setModelId("m-1").setSessionId("sess-1").setContent("继续");
        aiChatService.chat(req);

        verify(chatSessionMapper, never()).insert(any(ChatSessionDO.class));
        verify(chatSessionMapper).updateById(existing);
        assertThat(existing.getUpdateTime()).isNotNull();
    }

    @Test
    @DisplayName("流式对话：应推送思考与正文分片、完成落盘并投递 QA 消息，异常时应关闭 SseEmitter")
    void streamChatCompleteAndErrorBranches() {
        AiResolvedModel resolved = new AiResolvedModel().setId("m-1").setModel("r1").setVision(false);
        when(aiModelService.resolveModelById("m-1")).thenReturn(resolved);
        when(aiServicesBuilder.makeAiService(eq(resolved), eq(CatAiService.class), any())).thenReturn(catAiService);

        AtomicBoolean okStarted = new AtomicBoolean(false);
        TokenStream completeStream = buildMockTokenStream(true, okStarted);
        when(catAiService.chatStream(anyString(), anyString(), anyList(), any())).thenReturn(completeStream);

        Object res = aiChatService.chat(new ChatRequestDTO().setModelId("m-1").setContent("你好").setStream(true));
        assertThat(res).isInstanceOf(SseEmitter.class);
        assertThat(okStarted.get()).isTrue();
        verify(chatSessionMapper).insert(any(ChatSessionDO.class));
        verify(chatMessageMapper, times(2)).insert(any(ChatMessageDO.class));
        verify(qaVectorProducer).send(any(QaVectorMessage.class));

        // 异常分支：推送标准错误帧后结束流，且不向前端泄露内部异常堆栈
        AtomicBoolean errStarted = new AtomicBoolean(false);
        TokenStream errorStream = buildMockTokenStream(false, errStarted);
        when(catAiService.chatStream(anyString(), anyString(), anyList(), any())).thenReturn(errorStream);
        Object errRes = aiChatService.chat(new ChatRequestDTO().setModelId("m-1").setContent("触发异常").setStream(true));
        assertThat(errRes).isInstanceOf(SseEmitter.class);
        assertThat(errStarted.get()).isTrue();

        assertThat(aiChatService.resolveStreamErrorMessage(new BaseBusinessException("模型余额不足")))
                .isEqualTo("模型余额不足");
        assertThat(aiChatService.resolveStreamErrorMessage(new RuntimeException(new HttpTimeoutException("read timed out"))))
                .isEqualTo("上游模型响应超时，请稍后重试");
        assertThat(aiChatService.resolveStreamErrorMessage(new SocketTimeoutException("Read timed out")))
                .isEqualTo("上游模型响应超时，请稍后重试");
        assertThat(aiChatService.resolveStreamErrorMessage(new IllegalStateException("internal sql error")))
                .isEqualTo("AI 服务响应异常，请稍后重试");

        // 校验定时心跳已按默认 15s 启动，并在流正常/异常结束时均及时取消
        verify(sseHeartbeatScheduler, times(2))
                .scheduleAtFixedRate(any(Runnable.class), eq(15_000L), eq(15_000L), eq(TimeUnit.MILLISECONDS));
        verify(heartbeatFuture, times(2)).cancel(false);

        // 校验失败的新会话已清理残留记忆
        verify(dbMemoryStore).deleteMessages(anyString());
    }

    @Test
    @DisplayName("流式对话：应正确序列化 meta/status JSON，工具执行推送进度，且已有会话出错时回滚记忆快照")
    void streamChatMetaStatusAndExistingSessionMemoryRollback() throws Exception {
        // 1. 校验 ChatMetaVO 序列化键名为 isNewSession（而非 Lombok 默认剥离后的 newSession）
        String metaJson = objectMapper.writeValueAsString(new ChatMetaVO()
                .setSessionId("s-meta").setMessageId("m-meta").setNewSession(true));
        assertThat(metaJson)
                .contains("\"sessionId\":\"s-meta\"")
                .contains("\"messageId\":\"m-meta\"")
                .contains("\"isNewSession\":true")
                .doesNotContain("\"newSession\"");

        String statusJson = objectMapper.writeValueAsString(new ChatStatusVO()
                .setStage("PARSING_FILE").setMessage("正在解析文档 report.pdf…").setDetail("report.pdf"));
        assertThat(statusJson).contains("\"stage\":\"PARSING_FILE\"").contains("\"detail\":\"report.pdf\"");

        // 2. 续聊已有会话：工具触发 + 异常时应恢复至调用前记忆快照且不落库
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
        Object res = aiChatService.chat(dto);
        assertThat(res).isInstanceOf(SseEmitter.class);

        verify(chatMessageMapper, never()).insert(any(ChatMessageDO.class));
        verify(dbMemoryStore).updateMessages(eq("sess-existing"), eq(previousMemory));
        verify(heartbeatFuture).cancel(false);
    }

    @Test
    @DisplayName("流式对话：客户端在首包到达前已断开时应取消上游 StreamingHandle、跳过落库并清理新会话记忆")
    void streamChatShouldCancelUpstreamHandleWhenClientAlreadyDisconnected() {
        AiResolvedModel resolved = new AiResolvedModel().setId("m-1").setModel("r1").setVision(false);
        when(aiModelService.resolveModelById("m-1")).thenReturn(resolved);
        when(aiServicesBuilder.makeAiService(eq(resolved), eq(CatAiService.class), any())).thenReturn(catAiService);

        StreamingHandle handle = mock(StreamingHandle.class);
        when(handle.isCancelled()).thenReturn(false);

        TokenStream stream = mock(TokenStream.class);
        AtomicReference<BiConsumer<PartialResponse, PartialResponseContext>> onPartialRef = new AtomicReference<>();
        AtomicReference<Consumer<ChatResponse>> onCompleteRef = new AtomicReference<>();
        when(stream.beforeToolExecution(any())).thenReturn(stream);
        when(stream.onToolExecuted(any())).thenReturn(stream);
        when(stream.onPartialResponseWithContext(any())).thenAnswer(inv -> {
            onPartialRef.set(inv.getArgument(0));
            return stream;
        });
        when(stream.onPartialThinkingWithContext(any())).thenReturn(stream);
        when(stream.onCompleteResponse(any())).thenAnswer(inv -> {
            onCompleteRef.set(inv.getArgument(0));
            return stream;
        });
        when(stream.onError(any())).thenReturn(stream);
        when(catAiService.chatStream(anyString(), anyString(), anyList(), any())).thenReturn(stream);

        SseEmitter emitter = (SseEmitter) aiChatService.chat(
                new ChatRequestDTO().setModelId("m-1").setContent("测试断连取消").setStream(true));

        // 模拟客户端在首包到达前主动断开连接
        emitter.complete();
        // 触发 SseEmitter.send 抛 IllegalStateException（等价于客户端已断）后的首包回调
        onPartialRef.get().accept(new PartialResponse("首个分片"), new PartialResponseContext(handle));
        onCompleteRef.get().accept(ChatResponse.builder()
                .aiMessage(AiMessage.builder().text("不应落库").build())
                .build());

        verify(handle).cancel();
        verify(chatSessionMapper, never()).insert(any(ChatSessionDO.class));
        verify(chatMessageMapper, never()).insert(any(ChatMessageDO.class));
        verify(dbMemoryStore).deleteMessages(anyString());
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

        // 会话游标分页（不反转，多查 1 条判 hasMore 并编码 (updateTime, id)）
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

        // 消息标准分页与游标分页：参数校验与归属权校验
        assertThatThrownBy(() -> aiChatService.messages(null))
                .isInstanceOf(BaseBusinessException.class);
        assertThatThrownBy(() -> aiChatService.messagesCursorPage(null))
                .isInstanceOf(BaseBusinessException.class);
        assertThatThrownBy(() -> aiChatService.messagesCursorPage(new ChatMessageCursorQueryDTO().setSessionId(" ")))
                .isInstanceOf(BaseBusinessException.class);
        when(chatSessionMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> aiChatService.messages(new ChatMessageQueryDTO().setSessionId("s-bad")))
                .isInstanceOf(BaseBusinessException.class);
        assertThatThrownBy(() -> aiChatService.messagesCursorPage(new ChatMessageCursorQueryDTO().setSessionId("s-bad")))
                .isInstanceOf(BaseBusinessException.class);

        // 消息标准分页：页间倒序取第 1 页最新消息，页内反转为正序（旧 -> 新）
        when(chatSessionMapper.selectOne(any())).thenReturn(session);
        ChatMessageDO m30 = new ChatMessageDO().setId(30).setMessageId("msg-30").setSessionId("s-2")
                .setRole(ChatRole.ASSISTANT.name()).setContent("最新回复");
        ChatMessageDO m29 = new ChatMessageDO().setId(29).setMessageId("msg-29").setSessionId("s-2")
                .setRole(ChatRole.USER.name()).setContent("最新提问");
        ChatMessageDO m28 = new ChatMessageDO().setId(28).setMessageId("msg-28").setSessionId("s-2")
                .setRole(ChatRole.ASSISTANT.name()).setContent("上一轮回复");
        Page<ChatMessageDO> msgOffsetPage = new Page<>(1, 2, 10);
        msgOffsetPage.setRecords(List.of(m30, m29));
        when(chatMessageMapper.selectPage(any(), any())).thenReturn(msgOffsetPage);

        ChatMessageQueryDTO msgPageQuery = new ChatMessageQueryDTO().setSessionId("s-2");
        msgPageQuery.setCurrent(1);
        msgPageQuery.setSize(2);
        PageResult<ChatMessageVO> msgPageResult = aiChatService.messages(msgPageQuery);
        assertThat(msgPageResult.getTotal()).isEqualTo(10);
        assertThat(msgPageResult.getRecords()).extracting(ChatMessageVO::getId).containsExactly(29, 30);

        // 消息游标分页：有更多历史时多查 1 条判 hasMore，截断并反转为正序（旧 -> 新）
        Page<ChatMessageDO> firstMsgPage = new Page<>(1, 3, false);
        firstMsgPage.setRecords(List.of(m30, m29, m28));
        when(chatMessageMapper.selectPage(any(), any())).thenReturn(firstMsgPage);

        ChatMessageCursorQueryDTO firstCursorQuery = new ChatMessageCursorQueryDTO().setSessionId("s-2");
        firstCursorQuery.setSize(2);
        CursorResult<ChatMessageVO> firstResult = aiChatService.messagesCursorPage(firstCursorQuery);
        assertThat(firstResult.isHasMore()).isTrue();
        assertThat(CursorCodec.decodeIntId(firstResult.getNextCursor())).isEqualTo(29);
        assertThat(firstResult.getSize()).isEqualTo(2);
        assertThat(firstResult.getRecords()).extracting(ChatMessageVO::getId).containsExactly(29, 30);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Page<ChatMessageDO>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        verify(chatMessageMapper, times(2)).selectPage(pageCaptor.capture(), any());
        Page<ChatMessageDO> cursorPageArg = pageCaptor.getAllValues().get(1);
        assertThat(cursorPageArg.getSize()).isEqualTo(3L);
        assertThat(cursorPageArg.searchCount()).isFalse();

        // 消息游标分页：带入 nextCursor 到达最旧页（不足 size + 1 条）hasMore=false 且 nextCursor=null
        ChatMessageDO m27 = new ChatMessageDO().setId(27).setMessageId("msg-27").setSessionId("s-2")
                .setRole(ChatRole.USER.name()).setContent("更早提问");
        Page<ChatMessageDO> lastMsgPage = new Page<>(1, 3, false);
        lastMsgPage.setRecords(List.of(m28, m27));
        when(chatMessageMapper.selectPage(any(), any())).thenReturn(lastMsgPage);

        ChatMessageCursorQueryDTO secondCursorQuery = new ChatMessageCursorQueryDTO().setSessionId("s-2");
        secondCursorQuery.setCursor(firstResult.getNextCursor());
        secondCursorQuery.setSize(2);
        CursorResult<ChatMessageVO> lastResult = aiChatService.messagesCursorPage(secondCursorQuery);
        assertThat(lastResult.isHasMore()).isFalse();
        assertThat(lastResult.getNextCursor()).isNull();
        assertThat(lastResult.getRecords()).extracting(ChatMessageVO::getId).containsExactly(27, 28);

        // 消息游标分页：空消息列表与超大 size 规范化
        Page<ChatMessageDO> emptyMsgPage = new Page<>(1, 101, false);
        emptyMsgPage.setRecords(List.of());
        when(chatMessageMapper.selectPage(any(), any())).thenReturn(emptyMsgPage);

        ChatMessageCursorQueryDTO emptyCursorQuery = new ChatMessageCursorQueryDTO().setSessionId("s-2");
        emptyCursorQuery.setSize(500);
        CursorResult<ChatMessageVO> emptyResult = aiChatService.messagesCursorPage(emptyCursorQuery);
        assertThat(emptyResult.getRecords()).isEmpty();
        assertThat(emptyResult.isHasMore()).isFalse();
        assertThat(emptyResult.getNextCursor()).isNull();
        assertThat(emptyResult.getSize()).isEqualTo(CursorQuery.MAX_SIZE);

        AiModelVO modelVO = new AiModelVO();
        modelVO.setId("m-1");
        when(aiModelService.listByType(ModelType.CHAT)).thenReturn(List.of(modelVO));
        assertThat(aiChatService.chatModels()).hasSize(1);

        // 文件上传：合法图片、非法扩展类型、空文件
        MockMultipartFile validPng = new MockMultipartFile("uploadFile", "a.png", "image/png", new byte[]{1, 2});
        FileInfoVO uploaded = new FileInfoVO();
        uploaded.setId("f-1");
        when(fileService.uploadAgentFile(validPng)).thenReturn(uploaded);
        assertThat(aiChatService.fileUpload(validPng).getId()).isEqualTo("f-1");

        MockMultipartFile badExe = new MockMultipartFile("uploadFile", "a.exe", "application/x-msdownload", new byte[]{1});
        assertThatThrownBy(() -> aiChatService.fileUpload(badExe))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("不在解析范围内");

        MockMultipartFile emptyFile = new MockMultipartFile("uploadFile", "empty.png", "image/png", new byte[0]);
        assertThatThrownBy(() -> aiChatService.fileUpload(emptyFile))
                .isInstanceOf(BaseBusinessException.class);

        MockHttpServletRequest req = new MockHttpServletRequest();
        MockHttpServletResponse resp = new MockHttpServletResponse();
        aiChatService.fileDownload("f-1", req, resp);
        verify(fileService).downloadAgentFile("f-1", req, resp);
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
