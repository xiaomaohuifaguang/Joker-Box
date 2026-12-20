package com.cat.simple.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.CursorCodec;
import com.cat.common.model.page.CursorQuery;
import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.common.security.util.SecurityUtils;
import com.cat.common.web.filter.TraceIdFilter;
import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.constant.AiConstants;
import com.cat.simple.ai.enums.ChatRole;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.langchain4j.service.AiServicesBuilder;
import com.cat.simple.ai.langchain4j.service.CatAiService;
import com.cat.simple.ai.mapper.ChatMessageMapper;
import com.cat.simple.ai.mapper.ChatSessionMapper;
import com.cat.simple.ai.model.convert.AiConvert;
import com.cat.simple.ai.model.dto.ChatMessageCursorQueryDTO;
import com.cat.simple.ai.model.dto.ChatMessageQueryDTO;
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
import org.slf4j.MDC;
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
import java.util.Collections;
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
    public PageResult<ChatSessionVO> sessions(PageQuery query) {
        String userId = String.valueOf(SecurityUtils.getUserId());
        LambdaQueryWrapper<ChatSessionDO> wrapper = new LambdaQueryWrapper<ChatSessionDO>()
                .eq(ChatSessionDO::getUserId, userId);
        if (query != null && StringUtils.hasText(query.getSearch())) {
            wrapper.like(ChatSessionDO::getTitle, query.getSearch().trim());
        }
        wrapper.orderByDesc(ChatSessionDO::getUpdateTime)
                .orderByDesc(ChatSessionDO::getId);
        Page<ChatSessionDO> page = chatSessionMapper.selectPage(PageUtils.toPage(query), wrapper);
        return PageUtils.toPageResult(page, AiConvert.INSTANCE::toChatSessionVO);
    }

    @Override
    public CursorResult<ChatSessionVO> sessionsCursorPage(CursorQuery query) {
        String userId = String.valueOf(SecurityUtils.getUserId());
        int size = query == null ? CursorQuery.DEFAULT_SIZE : query.getSafeSize();
        CursorCodec.TimeIdCursor cursor = query != null && query.hasCursor()
                ? CursorCodec.decodeTimeAndIntId(query.getCursor())
                : null;

        LambdaQueryWrapper<ChatSessionDO> wrapper = new LambdaQueryWrapper<ChatSessionDO>()
                .eq(ChatSessionDO::getUserId, userId);
        if (query != null && StringUtils.hasText(query.getSearch())) {
            wrapper.like(ChatSessionDO::getTitle, query.getSearch().trim());
        }
        if (cursor != null) {
            if (cursor.time() != null) {
                wrapper.and(w -> w.lt(ChatSessionDO::getUpdateTime, cursor.time())
                        .or(eq -> eq.eq(ChatSessionDO::getUpdateTime, cursor.time())
                                .lt(ChatSessionDO::getId, cursor.id())));
            } else {
                wrapper.lt(ChatSessionDO::getId, cursor.id());
            }
        }
        wrapper.orderByDesc(ChatSessionDO::getUpdateTime)
                .orderByDesc(ChatSessionDO::getId);

        Page<ChatSessionDO> page = chatSessionMapper.selectPage(new Page<>(1, size + 1L, false), wrapper);
        List<ChatSessionDO> fetched = page == null || page.getRecords() == null
                ? Collections.emptyList()
                : page.getRecords();
        if (fetched.isEmpty()) {
            return CursorResult.empty(size);
        }
        boolean hasMore = fetched.size() > size;
        List<ChatSessionDO> kept = hasMore ? fetched.subList(0, size) : fetched;
        List<ChatSessionVO> records = kept.stream().map(AiConvert.INSTANCE::toChatSessionVO).toList();
        String nextCursor = hasMore
                ? CursorCodec.encodeTimeAndId(kept.getLast().getUpdateTime(), kept.getLast().getId())
                : null;
        return CursorResult.of(records, hasMore, nextCursor, size);
    }

    @Override
    public PageResult<ChatMessageVO> messages(ChatMessageQueryDTO query) {
        if (query == null || !StringUtils.hasText(query.getSessionId())) {
            throw new BaseBusinessException("会话 ID 不能为空");
        }
        String sessionId = requireOwnedSessionId(query.getSessionId());
        Page<ChatMessageDO> page = chatMessageMapper.selectPage(
                PageUtils.toPage(query),
                new LambdaQueryWrapper<ChatMessageDO>()
                        .eq(ChatMessageDO::getSessionId, sessionId)
                        .orderByDesc(ChatMessageDO::getId));
        List<ChatMessageDO> fetched = page == null || page.getRecords() == null
                ? Collections.emptyList()
                : page.getRecords();
        List<ChatMessageVO> records = toReversedMessageVOs(fetched, fetched.size());
        long total = page == null ? 0L : page.getTotal();
        long current = page == null ? query.getSafeCurrent() : page.getCurrent();
        long size = page == null ? query.getSafeSize() : page.getSize();
        return PageResult.of(records, total, current, size);
    }

    @Override
    public CursorResult<ChatMessageVO> messagesCursorPage(ChatMessageCursorQueryDTO query) {
        if (query == null || !StringUtils.hasText(query.getSessionId())) {
            throw new BaseBusinessException("会话 ID 不能为空");
        }
        String sessionId = requireOwnedSessionId(query.getSessionId());
        int size = query.getSafeSize();
        Integer beforeId = query.hasCursor() ? CursorCodec.decodeIntId(query.getCursor()) : null;

        // 按自增主键倒序多查 1 条（跳过 COUNT）判断 hasMore，避免续聊产生新消息后向上翻页出现偏移重复
        LambdaQueryWrapper<ChatMessageDO> wrapper = new LambdaQueryWrapper<ChatMessageDO>()
                .eq(ChatMessageDO::getSessionId, sessionId)
                .lt(beforeId != null, ChatMessageDO::getId, beforeId)
                .orderByDesc(ChatMessageDO::getId);
        Page<ChatMessageDO> page = chatMessageMapper.selectPage(new Page<>(1, size + 1L, false), wrapper);
        List<ChatMessageDO> fetched = page == null || page.getRecords() == null
                ? Collections.emptyList()
                : page.getRecords();
        if (fetched.isEmpty()) {
            return CursorResult.empty(size);
        }
        boolean hasMore = fetched.size() > size;
        int limit = hasMore ? size : fetched.size();
        // 将倒序查询出的最新 N 条反转为由旧到新正序，前端首屏可直接渲染、上拉翻页可直接头部拼接
        List<ChatMessageVO> records = toReversedMessageVOs(fetched, limit);
        String nextCursor = hasMore ? CursorCodec.encodeId(records.getFirst().getId()) : null;
        return CursorResult.of(records, hasMore, nextCursor, size);
    }

    private String requireOwnedSessionId(String rawSessionId) {
        String sessionId = rawSessionId.trim();
        String userId = String.valueOf(SecurityUtils.getUserId());
        ChatSessionDO session = chatSessionMapper.selectOne(new LambdaQueryWrapper<ChatSessionDO>()
                .eq(ChatSessionDO::getSessionId, sessionId)
                .eq(ChatSessionDO::getUserId, userId));
        if (session == null) {
            throw new BaseBusinessException("会话 ID 无效");
        }
        return sessionId;
    }

    private List<ChatMessageVO> toReversedMessageVOs(List<ChatMessageDO> descending, int limit) {
        if (descending == null || descending.isEmpty() || limit <= 0) {
            return Collections.emptyList();
        }
        List<ChatMessageVO> records = new ArrayList<>(limit);
        for (int i = limit - 1; i >= 0; i--) {
            records.add(AiConvert.INSTANCE.toChatMessageVO(descending.get(i)));
        }
        return records;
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
        String traceId = MDC.get(TraceIdFilter.MDC_KEY);
        sseEmitter.onTimeout(() -> runWithTraceId(traceId, () -> {
            log.warn("[AI-SSE] 流式连接超时 sessionId={}, messageId={}",
                    chatSession.getSessionId(), ansMessage.getMessageId());
            if (completed.compareAndSet(false, true)) {
                sendSseErrorAndComplete(sseEmitter, "对话响应超时，请稍后重试");
            }
        }));

        TokenStream tokenStream = catAiService.chatStream(
                chatSession.getSessionId(), askContent, imageContents, invocationParameters);

        tokenStream
                .onToolExecuted(exec -> runWithTraceId(traceId, () ->
                        log.info("[AI-Tool] 工具执行完成 sessionId={}, request={}",
                                chatSession.getSessionId(), exec.request())))
                .onPartialResponseWithContext((partialResponse, ctx) -> runWithTraceId(traceId, () -> {
                    ChatChunkVO chunk = new ChatChunkVO()
                            .setSessionId(ansMessage.getSessionId())
                            .setMessageId(ansMessage.getMessageId())
                            .setContent(partialResponse.text());
                    sendSseChunk(sseEmitter, HttpResult.back(chunk));
                }))
                .onPartialThinkingWithContext((partialThinking, ctx) -> runWithTraceId(traceId, () -> {
                    ChatChunkVO chunk = new ChatChunkVO()
                            .setSessionId(ansMessage.getSessionId())
                            .setMessageId(ansMessage.getMessageId())
                            .setReasonContent(partialThinking.text());
                    sendSseChunk(sseEmitter, HttpResult.back(chunk));
                }))
                .onCompleteResponse(response -> runWithTraceId(traceId, () -> {
                    fillAssistantMessage(ansMessage, response);
                    persistTurnAndDispatchQa(chatSession, isNewSession, askMessage, ansMessage);
                    if (completed.compareAndSet(false, true)) {
                        sendSseChunk(sseEmitter, HttpResult.back("[DONE]"));
                        sseEmitter.complete();
                    }
                }))
                .onError(throwable -> runWithTraceId(traceId, () -> {
                    log.error("[AI-SSE] 流式对话异常 sessionId={}, messageId={}",
                            chatSession.getSessionId(), ansMessage.getMessageId(), throwable);
                    if (completed.compareAndSet(false, true)) {
                        sendSseErrorAndComplete(sseEmitter, resolveStreamErrorMessage(throwable));
                    }
                }))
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

    private void runWithTraceId(String traceId, Runnable action) {
        if (!StringUtils.hasText(traceId)) {
            action.run();
            return;
        }
        String previous = MDC.get(TraceIdFilter.MDC_KEY);
        MDC.put(TraceIdFilter.MDC_KEY, traceId);
        try {
            action.run();
        } finally {
            if (previous == null) {
                MDC.remove(TraceIdFilter.MDC_KEY);
            } else {
                MDC.put(TraceIdFilter.MDC_KEY, previous);
            }
        }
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
