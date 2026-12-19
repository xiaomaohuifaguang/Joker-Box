package com.cat.simple.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.constant.AiConstants;
import com.cat.simple.ai.enums.ChatRole;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.langchain4j.service.AiServicesBuilder;
import com.cat.simple.ai.langchain4j.service.CatAiService;
import com.cat.simple.ai.mapper.ChatMessageMapper;
import com.cat.simple.ai.mapper.ChatSessionMapper;
import com.cat.simple.ai.model.convert.AiConvert;
import com.cat.simple.ai.model.dto.ChatRequestDTO;
import com.cat.simple.ai.model.entity.AiResolvedModel;
import com.cat.simple.ai.model.entity.ChatMessageDO;
import com.cat.simple.ai.model.entity.ChatSessionDO;
import com.cat.simple.ai.model.entity.QaVectorMessage;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.ChatChunkVO;
import com.cat.simple.ai.model.vo.ChatMessageVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
import com.cat.simple.ai.mq.QaVectorProducer;
import com.cat.simple.ai.service.AiChatService;
import com.cat.simple.ai.service.AiModelService;
import com.cat.simple.ai.service.AiSystemPromptService;
import com.cat.simple.file.model.vo.FileInfoVO;
import com.cat.simple.file.service.FileService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.invocation.InvocationParameters;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.TokenStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.CollectionUtils;
import org.springframework.util.InvalidMimeTypeException;
import org.springframework.util.MimeType;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * AI 对话、会话管理与多模态附件业务实现。
 * <p>
 * 注意：{@link #chat(ChatRequestDTO)} 包含异步流式 SSE 分支，严禁在方法入口加声明式 {@code @Transactional}，
 * 数据库落盘与事务提交后 QA 向量化投递统一收口在 {@link #persistTurnAndDispatchQa} 的编程式事务中完成。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChatServiceImpl implements AiChatService {

    private static final int DEFAULT_TITLE_MAX_LEN = 15;

    private static final List<MimeType> ALLOW_IMAGE_TYPES = List.of(
            MimeType.valueOf("image/jpeg"),
            MimeType.valueOf("image/png"),
            MimeType.valueOf("image/gif"),
            MimeType.valueOf("image/webp")
    );

    private static final List<MimeType> ALLOW_DOC_TYPES = List.of(
            MimeType.valueOf("application/pdf"),
            MimeType.valueOf("application/msword"),
            MimeType.valueOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            MimeType.valueOf("application/vnd.ms-excel"),
            MimeType.valueOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            MimeType.valueOf("application/vnd.ms-powerpoint"),
            MimeType.valueOf("application/vnd.openxmlformats-officedocument.presentationml.presentation")
    );

    private final AiModelService aiModelService;
    private final AiSystemPromptService aiSystemPromptService;
    private final AiServicesBuilder aiServicesBuilder;
    private final ChatSessionMapper chatSessionMapper;
    private final ChatMessageMapper chatMessageMapper;
    private final FileService fileService;
    private final QaVectorProducer qaVectorProducer;
    private final TransactionTemplate transactionTemplate;
    private final AiProperties aiProperties;

    @Override
    public Object chat(ChatRequestDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getContent())) {
            throw new BaseBusinessException("对话内容不能为空");
        }
        String userId = String.valueOf(SecurityUtils.getUserId());
        LocalDateTime now = LocalDateTime.now();

        // 1. 解析附件元信息
        List<FileInfoVO> attachments = resolveAttachments(dto.getFileIds());

        // 2. 加载或初始化会话
        boolean isNewSession = !StringUtils.hasText(dto.getSessionId());
        ChatSessionDO chatSession = resolveOrInitSession(dto, userId, now);

        ChatMessageDO askMessage = new ChatMessageDO()
                .setMessageId(newUuid())
                .setSessionId(chatSession.getSessionId())
                .setRole(ChatRole.USER.name())
                .setContent(dto.getContent())
                .setFiles(attachments)
                .setCreateTime(now);

        ChatMessageDO ansMessage = new ChatMessageDO()
                .setMessageId(newUuid())
                .setSessionId(chatSession.getSessionId())
                .setRole(ChatRole.ASSISTANT.name());

        // 3. 解析模型、默认系统提示词并构建声明式 AI 服务
        AiResolvedModel resolvedModel = StringUtils.hasText(dto.getModelId())
                ? aiModelService.resolveModelById(dto.getModelId())
                : aiModelService.resolveDefaultModel(ModelType.CHAT);
        String defaultSystemPrompt = aiSystemPromptService.findPromptTextOrNull(AiConstants.DEFAULT_SYSTEM_PROMPT_ID);
        CatAiService catAiService = aiServicesBuilder.makeAiService(resolvedModel, CatAiService.class, defaultSystemPrompt);

        // 4. 组装多模态图片与文档工具提示上下文
        List<Content> imageContents = buildImageContents(resolvedModel, attachments);
        String askContent = appendDocAttachmentPrompt(dto.getContent(), attachments);
        InvocationParameters invocationParameters = InvocationParameters.from("userId", userId);

        // 5. 按需分流 SSE 流式或同步响应
        if (dto.isStream()) {
            return handleStreamChat(catAiService, chatSession, isNewSession, askMessage, ansMessage,
                    askContent, imageContents, invocationParameters);
        }
        return handleSyncChat(catAiService, chatSession, isNewSession, askMessage, ansMessage,
                askContent, imageContents, invocationParameters);
    }

    @Override
    public List<ChatSessionVO> sessions() {
        String userId = String.valueOf(SecurityUtils.getUserId());
        List<ChatSessionDO> list = chatSessionMapper.selectList(new LambdaQueryWrapper<ChatSessionDO>()
                .eq(ChatSessionDO::getUserId, userId)
                .orderByDesc(ChatSessionDO::getUpdateTime)
                .orderByDesc(ChatSessionDO::getId));
        return list.stream().map(AiConvert.INSTANCE::toChatSessionVO).toList();
    }

    @Override
    public List<ChatMessageVO> messages(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            throw new BaseBusinessException("会话 ID 不能为空");
        }
        String userId = String.valueOf(SecurityUtils.getUserId());
        ChatSessionDO session = chatSessionMapper.selectOne(new LambdaQueryWrapper<ChatSessionDO>()
                .eq(ChatSessionDO::getSessionId, sessionId)
                .eq(ChatSessionDO::getUserId, userId));
        if (session == null) {
            throw new BaseBusinessException("会话 ID 无效");
        }
        List<ChatMessageDO> list = chatMessageMapper.selectList(new LambdaQueryWrapper<ChatMessageDO>()
                .eq(ChatMessageDO::getSessionId, sessionId)
                .orderByAsc(ChatMessageDO::getCreateTime)
                .orderByAsc(ChatMessageDO::getId));
        return list.stream().map(AiConvert.INSTANCE::toChatMessageVO).toList();
    }

    @Override
    public List<AiModelVO> chatModels() {
        return aiModelService.listByType(ModelType.CHAT);
    }

    @Override
    public FileInfoVO fileUpload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BaseBusinessException("上传文件不能为空");
        }
        MimeType mimeType = parseMimeTypeOrNull(file.getContentType());
        if (mimeType == null) {
            throw new BaseBusinessException("未知类型上传");
        }
        if (!isAllowedImage(mimeType) && !isAllowedDoc(mimeType)) {
            throw new BaseBusinessException("文件类型不在解析范围内");
        }
        return fileService.uploadAgentFile(file);
    }

    @Override
    public void fileDownload(String fileId, HttpServletRequest request, HttpServletResponse response) {
        fileService.downloadAgentFile(fileId, request, response);
    }

    private SseEmitter handleStreamChat(CatAiService catAiService,
                                        ChatSessionDO chatSession,
                                        boolean isNewSession,
                                        ChatMessageDO askMessage,
                                        ChatMessageDO ansMessage,
                                        String askContent,
                                        List<Content> imageContents,
                                        InvocationParameters invocationParameters) {
        long timeoutMs = Math.max(10_000L, aiProperties.getSseTimeoutMs());
        SseEmitter sseEmitter = new SseEmitter(timeoutMs);
        AtomicBoolean completed = new AtomicBoolean(false);
        sseEmitter.onTimeout(() -> {
            log.warn("[AI-SSE] 流式连接超时 sessionId={}, messageId={}",
                    chatSession.getSessionId(), ansMessage.getMessageId());
            if (completed.compareAndSet(false, true)) {
                sendSseErrorAndComplete(sseEmitter, "对话响应超时，请稍后重试");
            }
        });

        TokenStream tokenStream = catAiService.chatStream(
                chatSession.getSessionId(), askContent, imageContents, invocationParameters);

        tokenStream
                .onToolExecuted(exec -> log.info("[AI-Tool] 工具执行完成 sessionId={}, request={}",
                        chatSession.getSessionId(), exec.request()))
                .onPartialResponseWithContext((partialResponse, ctx) -> {
                    ChatChunkVO chunk = new ChatChunkVO()
                            .setSessionId(ansMessage.getSessionId())
                            .setMessageId(ansMessage.getMessageId())
                            .setContent(partialResponse.text());
                    sendSseChunk(sseEmitter, HttpResult.back(chunk));
                })
                .onPartialThinkingWithContext((partialThinking, ctx) -> {
                    ChatChunkVO chunk = new ChatChunkVO()
                            .setSessionId(ansMessage.getSessionId())
                            .setMessageId(ansMessage.getMessageId())
                            .setReasonContent(partialThinking.text());
                    sendSseChunk(sseEmitter, HttpResult.back(chunk));
                })
                .onCompleteResponse(response -> {
                    fillAssistantMessage(ansMessage, response);
                    persistTurnAndDispatchQa(chatSession, isNewSession, askMessage, ansMessage);
                    if (completed.compareAndSet(false, true)) {
                        sendSseChunk(sseEmitter, HttpResult.back("[DONE]"));
                        sseEmitter.complete();
                    }
                })
                .onError(throwable -> {
                    log.error("[AI-SSE] 流式对话异常 sessionId={}, messageId={}",
                            chatSession.getSessionId(), ansMessage.getMessageId(), throwable);
                    if (completed.compareAndSet(false, true)) {
                        sendSseErrorAndComplete(sseEmitter, resolveStreamErrorMessage(throwable));
                    }
                })
                .start();

        return sseEmitter;
    }

    private HttpResult<ChatMessageVO> handleSyncChat(CatAiService catAiService,
                                                     ChatSessionDO chatSession,
                                                     boolean isNewSession,
                                                     ChatMessageDO askMessage,
                                                     ChatMessageDO ansMessage,
                                                     String askContent,
                                                     List<Content> imageContents,
                                                     InvocationParameters invocationParameters) {
        Result<String> result = catAiService.chatResult(
                chatSession.getSessionId(), askContent, imageContents, invocationParameters);
        ChatResponse finalResponse = result.finalResponse();
        AiMessage aiMessage = finalResponse == null ? null : finalResponse.aiMessage();
        TokenUsage usage = result.tokenUsage();

        ansMessage.setContent(result.content());
        ansMessage.setReasonContent(aiMessage == null ? null : aiMessage.thinking());
        ansMessage.setTokenCount(usage == null ? null : usage.totalTokenCount());
        ansMessage.setCreateTime(LocalDateTime.now());

        persistTurnAndDispatchQa(chatSession, isNewSession, askMessage, ansMessage);
        return HttpResult.back(AiConvert.INSTANCE.toChatMessageVO(ansMessage));
    }

    private void fillAssistantMessage(ChatMessageDO ansMessage, ChatResponse response) {
        AiMessage aiMessage = response == null ? null : response.aiMessage();
        TokenUsage usage = response == null ? null : response.tokenUsage();
        ansMessage.setContent(aiMessage == null ? null : aiMessage.text());
        ansMessage.setReasonContent(aiMessage == null ? null : aiMessage.thinking());
        ansMessage.setTokenCount(usage == null ? null : usage.totalTokenCount());
        ansMessage.setCreateTime(LocalDateTime.now());
    }

    private void persistTurnAndDispatchQa(ChatSessionDO chatSession,
                                          boolean isNewSession,
                                          ChatMessageDO askMessage,
                                          ChatMessageDO ansMessage) {
        LocalDateTime finishTime = ansMessage.getCreateTime() != null
                ? ansMessage.getCreateTime()
                : LocalDateTime.now();

        Runnable dbAction = () -> {
            if (isNewSession) {
                chatSessionMapper.insert(chatSession);
            } else {
                chatSession.setUpdateTime(finishTime);
                chatSessionMapper.updateById(chatSession);
            }
            chatMessageMapper.insert(askMessage);
            chatMessageMapper.insert(ansMessage);

            QaVectorMessage qaMessage = new QaVectorMessage()
                    .setId(newUuid())
                    .setSessionId(chatSession.getSessionId())
                    .setQuestionMessageId(askMessage.getMessageId())
                    .setQuestion(askMessage.getContent())
                    .setAnswerMessageId(ansMessage.getMessageId())
                    .setAnswer(ansMessage.getContent())
                    .setCreateBy(chatSession.getUserId())
                    .setCreateTime(finishTime);
            TransactionUtils.afterCommit(() -> qaVectorProducer.send(qaMessage));
        };

        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> dbAction.run());
        } else {
            dbAction.run();
        }
    }

    private List<FileInfoVO> resolveAttachments(List<String> fileIds) {
        List<FileInfoVO> result = new ArrayList<>();
        if (CollectionUtils.isEmpty(fileIds)) {
            return result;
        }
        for (String fileId : fileIds) {
            if (StringUtils.hasText(fileId)) {
                FileInfoVO info = fileService.getAgentFileInfoById(fileId.trim());
                if (info != null) {
                    result.add(info);
                }
            }
        }
        return result;
    }

    private ChatSessionDO resolveOrInitSession(ChatRequestDTO dto, String userId, LocalDateTime now) {
        if (StringUtils.hasText(dto.getSessionId())) {
            ChatSessionDO existing = chatSessionMapper.selectOne(new LambdaQueryWrapper<ChatSessionDO>()
                    .eq(ChatSessionDO::getSessionId, dto.getSessionId().trim())
                    .eq(ChatSessionDO::getUserId, userId));
            if (existing == null) {
                throw new BaseBusinessException("会话 ID 无效或无权访问");
            }
            return existing;
        }
        return new ChatSessionDO()
                .setSessionId(newUuid())
                .setUserId(userId)
                .setTitle(buildDefaultTitle(dto.getContent()))
                .setCreateTime(now)
                .setUpdateTime(now);
    }

    private List<Content> buildImageContents(AiResolvedModel resolvedModel, List<FileInfoVO> attachments) {
        List<Content> contents = new ArrayList<>();
        if (!Boolean.TRUE.equals(resolvedModel.getVision()) || CollectionUtils.isEmpty(attachments)) {
            return contents;
        }
        for (FileInfoVO fileInfo : attachments) {
            MimeType mimeType = parseMimeTypeOrNull(fileInfo.getContentType());
            if (mimeType == null || !isAllowedImage(mimeType)) {
                continue;
            }
            String base64 = fileService.getAgentFileBase64WithoutMimeType(fileInfo.getId());
            contents.add(ImageContent.from(base64, fileInfo.getContentType()));
        }
        return contents;
    }

    private String appendDocAttachmentPrompt(String rawContent, List<FileInfoVO> attachments) {
        if (CollectionUtils.isEmpty(attachments)) {
            return rawContent;
        }
        List<FileInfoVO> docFiles = new ArrayList<>();
        for (FileInfoVO fileInfo : attachments) {
            MimeType mimeType = parseMimeTypeOrNull(fileInfo.getContentType());
            if (mimeType != null && isAllowedDoc(mimeType)) {
                docFiles.add(fileInfo);
            }
        }
        if (docFiles.isEmpty()) {
            return rawContent;
        }
        String listContent = docFiles.stream()
                .map(info -> String.format("名称: %s, 文件id: %s", info.getFilename(), info.getId()))
                .collect(Collectors.joining("\n"));
        return rawContent + "\n用户上传文件\n" + listContent + "\n";
    }

    private void sendSseChunk(SseEmitter sseEmitter, Object payload) {
        try {
            sseEmitter.send(payload);
        } catch (IOException ex) {
            log.warn("[AI-SSE] 推送分片失败（客户端可能已断开）: {}", ex.getMessage());
            sseEmitter.completeWithError(ex);
        }
    }

    private void sendSseErrorAndComplete(SseEmitter sseEmitter, String message) {
        try {
            sseEmitter.send(HttpResult.back(HttpResultStatus.ERROR.code(), null, message));
            sseEmitter.complete();
        } catch (IOException | IllegalStateException ex) {
            log.warn("[AI-SSE] 推送错误帧失败（客户端可能已断开）: {}", ex.getMessage());
            sseEmitter.completeWithError(ex);
        }
    }

    String resolveStreamErrorMessage(Throwable throwable) {
        if (throwable instanceof BaseBusinessException biz && StringUtils.hasText(biz.getMessage())) {
            return biz.getMessage();
        }
        return "AI 服务响应异常，请稍后重试";
    }

    private String buildDefaultTitle(String content) {
        if (!StringUtils.hasText(content)) {
            return "新对话";
        }
        String trimmed = content.trim();
        return trimmed.length() > DEFAULT_TITLE_MAX_LEN
                ? trimmed.substring(0, DEFAULT_TITLE_MAX_LEN) + "..."
                : trimmed;
    }

    private MimeType parseMimeTypeOrNull(String contentType) {
        if (!StringUtils.hasText(contentType)) {
            return null;
        }
        try {
            return MimeType.valueOf(contentType.trim());
        } catch (InvalidMimeTypeException ex) {
            return null;
        }
    }

    private boolean isAllowedImage(MimeType mimeType) {
        return ALLOW_IMAGE_TYPES.stream().anyMatch(allowed -> allowed.equalsTypeAndSubtype(mimeType));
    }

    private boolean isAllowedDoc(MimeType mimeType) {
        return ALLOW_DOC_TYPES.stream().anyMatch(allowed -> allowed.equalsTypeAndSubtype(mimeType));
    }

    private String newUuid() {
        return UUID.randomUUID().toString().replace("-", "");
    }

}
