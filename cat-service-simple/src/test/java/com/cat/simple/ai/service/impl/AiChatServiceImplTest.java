package com.cat.simple.ai.service.impl;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.constant.AiConstants;
import com.cat.simple.ai.enums.ChatRole;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.langchain4j.service.AiServicesBuilder;
import com.cat.simple.ai.langchain4j.service.CatAiService;
import com.cat.simple.ai.mapper.ChatMessageMapper;
import com.cat.simple.ai.mapper.ChatSessionMapper;
import com.cat.simple.ai.model.dto.ChatRequestDTO;
import com.cat.simple.ai.model.entity.AiResolvedModel;
import com.cat.simple.ai.model.entity.ChatMessageDO;
import com.cat.simple.ai.model.entity.ChatSessionDO;
import com.cat.simple.ai.model.entity.QaVectorMessage;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.ChatMessageVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
import com.cat.simple.ai.mq.QaVectorProducer;
import com.cat.simple.ai.service.AiModelService;
import com.cat.simple.ai.service.AiSystemPromptService;
import com.cat.simple.file.model.vo.FileInfoVO;
import com.cat.simple.file.service.FileService;
import com.cat.simple.support.TestSecuritySupport;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.invocation.InvocationParameters;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.PartialResponse;
import dev.langchain4j.model.chat.response.PartialResponseContext;
import dev.langchain4j.model.chat.response.PartialThinking;
import dev.langchain4j.model.chat.response.PartialThinkingContext;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.TokenStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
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
    private FileService fileService;
    @Mock
    private QaVectorProducer qaVectorProducer;
    @Mock
    private CatAiService catAiService;

    private AiChatServiceImpl aiChatService;

    @BeforeEach
    void setUp() {
        AiProperties props = new AiProperties();
        aiChatService = new AiChatServiceImpl(
                aiModelService,
                aiSystemPromptService,
                aiServicesBuilder,
                chatSessionMapper,
                chatMessageMapper,
                fileService,
                qaVectorProducer,
                null,
                props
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
        assertThat(aiChatService.resolveStreamErrorMessage(new IllegalStateException("internal sql error")))
                .isEqualTo("AI 服务响应异常，请稍后重试");
    }

    @Test
    @DisplayName("会话列表、历史消息、模型列表与附件上传下载校验应符合预期")
    void sessionsMessagesModelsAndFileTransfer() {
        ChatSessionDO session = new ChatSessionDO()
                .setId(1).setSessionId("s-1").setUserId("42").setTitle("对话1").setUpdateTime(LocalDateTime.now());
        when(chatSessionMapper.selectList(any())).thenReturn(List.of(session));
        List<ChatSessionVO> sessions = aiChatService.sessions();
        assertThat(sessions).hasSize(1);
        assertThat(sessions.getFirst().getTitle()).isEqualTo("对话1");

        assertThatThrownBy(() -> aiChatService.messages(" "))
                .isInstanceOf(BaseBusinessException.class);
        when(chatSessionMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> aiChatService.messages("s-bad"))
                .isInstanceOf(BaseBusinessException.class);

        when(chatSessionMapper.selectOne(any())).thenReturn(session);
        ChatMessageDO msg = new ChatMessageDO().setId(10).setMessageId("msg-1").setSessionId("s-1")
                .setRole(ChatRole.USER.name()).setContent("hi");
        when(chatMessageMapper.selectList(any())).thenReturn(List.of(msg));
        List<ChatMessageVO> messages = aiChatService.messages("s-1");
        assertThat(messages).hasSize(1);
        assertThat(messages.getFirst().getContent()).isEqualTo("hi");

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
