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
import com.cat.simple.ai.langchain4j.store.DbMemoryStore;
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
import com.cat.simple.ai.model.vo.ChatMetaVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
import com.cat.simple.ai.model.vo.ChatStatusVO;
import com.cat.simple.ai.mq.QaVectorProducer;
import com.cat.simple.ai.service.AiChatService;
import com.cat.simple.ai.service.AiModelService;
import com.cat.simple.ai.service.AiSystemPromptService;
import com.cat.simple.config.ThreadPoolConfig;
import com.cat.simple.file.model.vo.FileInfoVO;
import com.cat.simple.file.service.FileService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.invocation.InvocationParameters;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingHandle;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.TokenStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.lang.NonNull;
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
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * AI 对话、会话管理与多模态附件业务实现。
 * <p>
 * 注意：{@link #chat(ChatRequestDTO)} 包含异步流式 SSE 分支，严禁在方法入口加声明式 {@code @Transactional}，
 * 数据库落盘与事务提交后 QA 向量化投递统一收口在 {@link #persistTurnAndDispatchQa} 的编程式事务中完成。
 */
@Slf4j
@Service
public class AiChatServiceImpl implements AiChatService {

    private static final int DEFAULT_TITLE_MAX_LEN = 15;

    static final String SSE_EVENT_META = "meta";
    static final String SSE_EVENT_STATUS = "status";
    static final String SSE_HEARTBEAT_COMMENT = "ping";

    static final String STAGE_READING_ATTACHMENTS = "READING_ATTACHMENTS";
    static final String STAGE_PARSING_FILE = "PARSING_FILE";
    static final String STAGE_CALLING_TOOL = "CALLING_TOOL";
    static final String STAGE_WAITING_MODEL = "WAITING_MODEL";

    private static final String TOOL_PARSE_TO_MARKDOWN = "parseToMarkdown";
    private static final String HEADER_ACCEL_BUFFERING = "X-Accel-Buffering";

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
    private final DbMemoryStore dbMemoryStore;
    private final FileService fileService;
    private final QaVectorProducer qaVectorProducer;
    private final TransactionTemplate transactionTemplate;
    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;
    private final Executor commonTaskExecutor;
    private final ScheduledExecutorService sseHeartbeatScheduler;

    @Autowired
    public AiChatServiceImpl(AiModelService aiModelService,
                             AiSystemPromptService aiSystemPromptService,
                             AiServicesBuilder aiServicesBuilder,
                             ChatSessionMapper chatSessionMapper,
                             ChatMessageMapper chatMessageMapper,
                             DbMemoryStore dbMemoryStore,
                             FileService fileService,
                             QaVectorProducer qaVectorProducer,
                             TransactionTemplate transactionTemplate,
                             AiProperties aiProperties,
                             ObjectMapper objectMapper,
                             @Qualifier(ThreadPoolConfig.COMMON_EXECUTOR) Executor commonTaskExecutor,
                             @Qualifier(ThreadPoolConfig.SSE_HEARTBEAT_SCHEDULER) ScheduledExecutorService sseHeartbeatScheduler) {
        this.aiModelService = aiModelService;
        this.aiSystemPromptService = aiSystemPromptService;
        this.aiServicesBuilder = aiServicesBuilder;
        this.chatSessionMapper = chatSessionMapper;
        this.chatMessageMapper = chatMessageMapper;
        this.dbMemoryStore = dbMemoryStore;
        this.fileService = fileService;
        this.qaVectorProducer = qaVectorProducer;
        this.transactionTemplate = transactionTemplate;
        this.aiProperties = aiProperties;
        this.objectMapper = objectMapper;
        this.commonTaskExecutor = commonTaskExecutor;
        this.sseHeartbeatScheduler = sseHeartbeatScheduler;
    }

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

        // 3. 解析模型、默认系统提示词并构建声明式 AI 服务（流建立前校验失败统一走 JSON 异常响应）
        AiResolvedModel resolvedModel = StringUtils.hasText(dto.getModelId())
                ? aiModelService.resolveModelById(dto.getModelId())
                : aiModelService.resolveDefaultModel(ModelType.CHAT);
        String defaultSystemPrompt = aiSystemPromptService.findPromptTextOrNull(AiConstants.DEFAULT_SYSTEM_PROMPT_ID);
        CatAiService catAiService = aiServicesBuilder.makeAiService(resolvedModel, CatAiService.class, defaultSystemPrompt);

        // 4. 组装文档工具提示上下文与调用参数
        String askContent = appendDocAttachmentPrompt(dto.getContent(), attachments);
        InvocationParameters invocationParameters = InvocationParameters.from("userId", userId);

        // 5. 按需分流 SSE 流式或同步响应（流式分支将耗时的图片读取与模型启动移入异步阶段，毫秒级返还 SseEmitter 并刷出首帧）
        if (dto.isStream()) {
            return handleStreamChat(catAiService, resolvedModel, chatSession, isNewSession,
                    askMessage, ansMessage, askContent, attachments, invocationParameters);
        }
        List<Content> imageContents = buildImageContents(resolvedModel, attachments);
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
                                        AiResolvedModel resolvedModel,
                                        ChatSessionDO chatSession,
                                        boolean isNewSession,
                                        ChatMessageDO askMessage,
                                        ChatMessageDO ansMessage,
                                        String askContent,
                                        List<FileInfoVO> attachments,
                                        InvocationParameters invocationParameters) {
        long timeoutMs = Math.max(10_000L, aiProperties.getSseTimeoutMs());
        String sessionId = chatSession.getSessionId();
        String messageId = ansMessage.getMessageId();
        String traceId = MDC.get(TraceIdFilter.MDC_KEY);

        SseEmitter sseEmitter = createSseEmitter(timeoutMs);
        AtomicReference<List<ChatMessage>> memorySnapshotRef = new AtomicReference<>();
        AtomicBoolean memoryMutated = new AtomicBoolean(false);
        AtomicBoolean memoryRestored = new AtomicBoolean(false);

        Runnable rollbackMemory = () -> rollbackMemoryIfNeeded(
                sessionId, isNewSession, memorySnapshotRef, memoryMutated, memoryRestored);

        StreamSession streamSession = new StreamSession(
                sseEmitter, sessionId, messageId, traceId, rollbackMemory);

        sseEmitter.onTimeout(() -> runWithTraceId(traceId, () -> {
            log.warn("[AI-SSE] 流式连接超时 sessionId={}, messageId={}", sessionId, messageId);
            streamSession.handleTimeout("对话响应超时，请稍后重试");
        }));
        sseEmitter.onError(ex -> runWithTraceId(traceId, () ->
                streamSession.handleClientDisconnect("SSE 连接异常", ex)));
        sseEmitter.onCompletion(() -> runWithTraceId(traceId, streamSession::handleCompletion));

        // 1. 建连即推送首帧元信息，促使代理与客户端立即确认流已建立
        streamSession.sendMeta(new ChatMetaVO()
                .setSessionId(sessionId)
                .setMessageId(messageId)
                .setNewSession(isNewSession));

        // 2. 启动定时心跳保活（: ping\n\n），覆盖附件读取、文档解析与慢模型首包等待全阶段
        streamSession.startHeartbeat(sseHeartbeatScheduler, aiProperties.getSseHeartbeatIntervalMs());

        // 3. 将耗时的图片拉取编码与上游模型流式启动提交异步池执行，毫秒级返还 SseEmitter
        Runnable streamTask = () -> runWithTraceId(traceId, () -> {
            try {
                if (streamSession.isClosed()) {
                    return;
                }
                List<Content> imageContents = Collections.emptyList();
                if (hasReadableImages(resolvedModel, attachments)) {
                    streamSession.sendStatus(STAGE_READING_ATTACHMENTS, "正在读取图片附件…", null);
                    imageContents = buildImageContents(resolvedModel, attachments);
                }
                if (streamSession.isClosed()) {
                    return;
                }

                // 发起模型调用前快照已有会话记忆，便于中途异常/断连/取消时回滚防止污染下次重试
                if (!isNewSession && dbMemoryStore != null) {
                    List<ChatMessage> existing = dbMemoryStore.getMessages(sessionId);
                    memorySnapshotRef.set(existing == null ? Collections.emptyList() : new ArrayList<>(existing));
                }

                streamSession.sendStatus(STAGE_WAITING_MODEL, "正在等待模型响应…", resolvedModel.getModel());

                memoryMutated.set(true);
                TokenStream tokenStream = catAiService.chatStream(
                        sessionId, askContent, imageContents, invocationParameters);

                tokenStream
                        .beforeToolExecution(beforeTool -> runWithTraceId(traceId, () -> {
                            if (streamSession.isClosed()) {
                                return;
                            }
                            emitToolStartStatus(streamSession, beforeTool.request(), attachments);
                        }))
                        .onToolExecuted(exec -> runWithTraceId(traceId, () -> {
                            log.info("[AI-Tool] 工具执行完成 sessionId={}, request={}", sessionId, exec.request());
                            if (!streamSession.isClosed()) {
                                streamSession.sendStatus(STAGE_WAITING_MODEL, "正在等待模型响应…", resolvedModel.getModel());
                            }
                        }))
                        .onPartialResponseWithContext((partialResponse, ctx) -> runWithTraceId(traceId, () -> {
                            if (!streamSession.registerAndCheckActive(ctx == null ? null : ctx.streamingHandle())) {
                                return;
                            }
                            ChatChunkVO chunk = new ChatChunkVO()
                                    .setSessionId(sessionId)
                                    .setMessageId(messageId)
                                    .setContent(partialResponse.text());
                            streamSession.sendChunk(HttpResult.back(chunk));
                        }))
                        .onPartialThinkingWithContext((partialThinking, ctx) -> runWithTraceId(traceId, () -> {
                            if (!streamSession.registerAndCheckActive(ctx == null ? null : ctx.streamingHandle())) {
                                return;
                            }
                            ChatChunkVO chunk = new ChatChunkVO()
                                    .setSessionId(sessionId)
                                    .setMessageId(messageId)
                                    .setReasonContent(partialThinking.text());
                            streamSession.sendChunk(HttpResult.back(chunk));
                        }))
                        .onCompleteResponse(response -> runWithTraceId(traceId, () -> {
                            if (streamSession.isClosed() || streamSession.isClientDisconnected()) {
                                log.info("[AI-SSE] 客户端已断开，跳过落库并回滚记忆 sessionId={}, messageId={}",
                                        sessionId, messageId);
                                rollbackMemory.run();
                                return;
                            }
                            fillAssistantMessage(ansMessage, response);
                            persistTurnAndDispatchQa(chatSession, isNewSession, askMessage, ansMessage);
                            streamSession.markPersisted();
                            streamSession.completeWithDone();
                        }))
                        .onError(throwable -> runWithTraceId(traceId, () -> {
                            if (streamSession.isClientDisconnected()) {
                                log.info("[AI-SSE] 客户端已断开，上游流已中止 sessionId={}, messageId={}",
                                        sessionId, messageId);
                                rollbackMemory.run();
                                return;
                            }
                            log.error("[AI-SSE] 流式对话异常 sessionId={}, messageId={}",
                                    sessionId, messageId, throwable);
                            rollbackMemory.run();
                            streamSession.completeWithErrorMessage(resolveStreamErrorMessage(throwable));
                        }))
                        .start();
            } catch (Throwable ex) {
                if (streamSession.isClientDisconnected()) {
                    log.info("[AI-SSE] 客户端已断开，流初始化终止 sessionId={}, messageId={}", sessionId, messageId);
                    rollbackMemory.run();
                    return;
                }
                log.error("[AI-SSE] 流式对话初始化异常 sessionId={}, messageId={}", sessionId, messageId, ex);
                rollbackMemory.run();
                streamSession.completeWithErrorMessage(resolveStreamErrorMessage(ex));
            }
        });

        if (commonTaskExecutor != null) {
            commonTaskExecutor.execute(streamTask);
        } else {
            streamTask.run();
        }
        return sseEmitter;
    }

    private SseEmitter createSseEmitter(long timeoutMs) {
        return new SseEmitter(timeoutMs) {
            @Override
            protected void extendResponse(@NonNull ServerHttpResponse outputMessage) {
                super.extendResponse(outputMessage);
                HttpHeaders headers = outputMessage.getHeaders();
                headers.set(HttpHeaders.CACHE_CONTROL, "no-cache, no-transform");
                headers.set(HEADER_ACCEL_BUFFERING, "no");
            }
        };
    }

    private boolean hasReadableImages(AiResolvedModel resolvedModel, List<FileInfoVO> attachments) {
        if (!Boolean.TRUE.equals(resolvedModel.getVision()) || CollectionUtils.isEmpty(attachments)) {
            return false;
        }
        for (FileInfoVO fileInfo : attachments) {
            MimeType mimeType = parseMimeTypeOrNull(fileInfo.getContentType());
            if (mimeType != null && isAllowedImage(mimeType)) {
                return true;
            }
        }
        return false;
    }

    private void emitToolStartStatus(StreamSession streamSession,
                                     ToolExecutionRequest request,
                                     List<FileInfoVO> attachments) {
        String toolName = request == null ? null : request.name();
        if (TOOL_PARSE_TO_MARKDOWN.equals(toolName)) {
            String filename = resolveParsingFilename(request.arguments(), attachments);
            String message = StringUtils.hasText(filename)
                    ? "正在解析文档 " + filename + "…"
                    : "正在解析文档…";
            streamSession.sendStatus(STAGE_PARSING_FILE, message, filename);
            return;
        }
        String message = StringUtils.hasText(toolName)
                ? "正在执行工具 " + toolName + "…"
                : "正在执行工具…";
        streamSession.sendStatus(STAGE_CALLING_TOOL, message, toolName);
    }

    private String resolveParsingFilename(String argumentsJson, List<FileInfoVO> attachments) {
        if (CollectionUtils.isEmpty(attachments)) {
            return null;
        }
        String fileId = extractFileIdFromArguments(argumentsJson);
        if (StringUtils.hasText(fileId)) {
            for (FileInfoVO info : attachments) {
                if (fileId.equals(info.getId()) && StringUtils.hasText(info.getFilename())) {
                    return info.getFilename();
                }
            }
        }
        for (FileInfoVO info : attachments) {
            MimeType mimeType = parseMimeTypeOrNull(info.getContentType());
            if (mimeType != null && isAllowedDoc(mimeType) && StringUtils.hasText(info.getFilename())) {
                return info.getFilename();
            }
        }
        return null;
    }

    private String extractFileIdFromArguments(String argumentsJson) {
        if (!StringUtils.hasText(argumentsJson) || objectMapper == null) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(argumentsJson);
            JsonNode node = root.get("fileId");
            if (node == null || node.isNull()) {
                node = root.get("arg0");
            }
            return node != null && node.isTextual() ? node.asText().trim() : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private void rollbackMemoryIfNeeded(String sessionId,
                                        boolean isNewSession,
                                        AtomicReference<List<ChatMessage>> memorySnapshotRef,
                                        AtomicBoolean memoryMutated,
                                        AtomicBoolean memoryRestored) {
        if (dbMemoryStore == null || !memoryMutated.get() || !memoryRestored.compareAndSet(false, true)) {
            return;
        }
        try {
            if (isNewSession) {
                dbMemoryStore.deleteMessages(sessionId);
                return;
            }
            List<ChatMessage> snapshot = memorySnapshotRef.get();
            if (snapshot == null || snapshot.isEmpty()) {
                dbMemoryStore.deleteMessages(sessionId);
            } else {
                dbMemoryStore.updateMessages(sessionId, snapshot);
            }
        } catch (Exception ex) {
            log.warn("[AI-SSE] 回滚会话记忆失败 sessionId={}: {}", sessionId, ex.getMessage());
        }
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

    String resolveStreamErrorMessage(Throwable throwable) {
        if (throwable instanceof BaseBusinessException biz && StringUtils.hasText(biz.getMessage())) {
            return biz.getMessage();
        }
        if (isTimeoutException(throwable)) {
            return "上游模型响应超时，请稍后重试";
        }
        return "AI 服务响应异常，请稍后重试";
    }

    private boolean isTimeoutException(Throwable throwable) {
        Throwable current = throwable;
        int depth = 0;
        while (current != null && depth++ < 8) {
            if (current instanceof java.net.http.HttpTimeoutException
                    || current instanceof java.net.SocketTimeoutException
                    || current instanceof java.util.concurrent.TimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    /**
     * 单个 SSE 流式对话连接的全生命周期协调器：
     * <ul>
     *   <li>串行化所有事件/分片/心跳/结束写入，避免并发 {@code send()} 与 {@code complete()} 竞态；</li>
     *   <li>统一管理定时心跳启停、客户端断连检测与 LangChain4j {@link StreamingHandle#cancel()} 及时取消；</li>
     *   <li>未正常落库即结束的连接自动触发记忆回滚，且所有回调均幂等不刷屏报错。</li>
     * </ul>
     */
    private final class StreamSession {

        private final SseEmitter emitter;
        private final String sessionId;
        private final String messageId;
        private final String traceId;
        private final Runnable rollbackMemory;
        private final Object sendLock = new Object();
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private final AtomicBoolean clientDisconnected = new AtomicBoolean(false);
        private final AtomicBoolean persisted = new AtomicBoolean(false);
        private final AtomicReference<StreamingHandle> streamingHandleRef = new AtomicReference<>();
        private final AtomicReference<ScheduledFuture<?>> heartbeatFutureRef = new AtomicReference<>();

        private StreamSession(SseEmitter emitter,
                              String sessionId,
                              String messageId,
                              String traceId,
                              Runnable rollbackMemory) {
            this.emitter = emitter;
            this.sessionId = sessionId;
            this.messageId = messageId;
            this.traceId = traceId;
            this.rollbackMemory = rollbackMemory;
        }

        void startHeartbeat(ScheduledExecutorService scheduler, long intervalMs) {
            if (scheduler == null || intervalMs <= 0L || closed.get()) {
                return;
            }
            ScheduledFuture<?> future = scheduler.scheduleAtFixedRate(
                    () -> runWithTraceId(traceId, this::sendHeartbeat),
                    intervalMs,
                    intervalMs,
                    TimeUnit.MILLISECONDS);
            heartbeatFutureRef.set(future);
            if (closed.get()) {
                cancelHeartbeat();
            }
        }

        void sendMeta(ChatMetaVO meta) {
            sendEvent(SseEmitter.event().name(SSE_EVENT_META).data(meta, MediaType.APPLICATION_JSON), "元信息首帧");
        }

        void sendStatus(String stage, String message, String detail) {
            ChatStatusVO status = new ChatStatusVO()
                    .setStage(stage)
                    .setMessage(message)
                    .setDetail(detail);
            sendEvent(SseEmitter.event().name(SSE_EVENT_STATUS).data(status, MediaType.APPLICATION_JSON), "阶段状态");
        }

        void sendChunk(Object payload) {
            sendEvent(SseEmitter.event().data(payload, MediaType.APPLICATION_JSON), "内容分片");
        }

        boolean registerAndCheckActive(StreamingHandle handle) {
            if (handle != null) {
                streamingHandleRef.set(handle);
                if (closed.get() || clientDisconnected.get()) {
                    cancelStreamingHandle(handle);
                    return false;
                }
            }
            return !closed.get() && !clientDisconnected.get();
        }

        void markPersisted() {
            persisted.set(true);
        }

        boolean isClosed() {
            return closed.get();
        }

        boolean isClientDisconnected() {
            return clientDisconnected.get();
        }

        void completeWithDone() {
            synchronized (sendLock) {
                if (!closed.compareAndSet(false, true)) {
                    return;
                }
                cancelHeartbeat();
                try {
                    emitter.send(SseEmitter.event().data(HttpResult.back("[DONE]"), MediaType.APPLICATION_JSON));
                    emitter.complete();
                } catch (IOException | IllegalStateException ex) {
                    log.warn("[AI-SSE] 推送结束帧失败（客户端可能已断开）sessionId={}, messageId={}: {}",
                            sessionId, messageId, ex.getMessage());
                }
            }
        }

        void completeWithErrorMessage(String message) {
            synchronized (sendLock) {
                if (!closed.compareAndSet(false, true)) {
                    return;
                }
                cancelHeartbeat();
                try {
                    emitter.send(SseEmitter.event().data(
                            HttpResult.back(HttpResultStatus.ERROR.code(), null, message),
                            MediaType.APPLICATION_JSON));
                    emitter.complete();
                } catch (IOException | IllegalStateException ex) {
                    log.warn("[AI-SSE] 推送错误帧失败（客户端可能已断开）sessionId={}, messageId={}: {}",
                            sessionId, messageId, ex.getMessage());
                }
            }
        }

        void handleTimeout(String message) {
            clientDisconnected.set(true);
            cancelUpstream();
            if (!persisted.get()) {
                rollbackMemory.run();
            }
            completeWithErrorMessage(message);
        }

        void handleClientDisconnect(String reason, Throwable ex) {
            boolean firstNotice = clientDisconnected.compareAndSet(false, true);
            boolean newlyClosed = closed.compareAndSet(false, true);
            cancelHeartbeat();
            cancelUpstream();
            if (!persisted.get()) {
                rollbackMemory.run();
            }
            if (firstNotice) {
                log.warn("[AI-SSE] {}（客户端可能已断开）sessionId={}, messageId={}: {}",
                        reason, sessionId, messageId, ex == null ? "closed" : ex.getMessage());
            }
            if (newlyClosed && ex instanceof IOException) {
                try {
                    emitter.completeWithError(ex);
                } catch (IllegalStateException ignored) {
                    // 连接已进入完成态时无需重复结束
                }
            }
        }

        void handleCompletion() {
            cancelHeartbeat();
            if (!persisted.get()) {
                clientDisconnected.set(true);
                closed.set(true);
                cancelUpstream();
                rollbackMemory.run();
            }
        }

        private void sendHeartbeat() {
            sendEvent(SseEmitter.event().comment(SSE_HEARTBEAT_COMMENT), "心跳保活帧");
        }

        private void sendEvent(SseEmitter.SseEventBuilder eventBuilder, String label) {
            synchronized (sendLock) {
                if (closed.get() || clientDisconnected.get()) {
                    return;
                }
                try {
                    emitter.send(eventBuilder);
                } catch (IOException | IllegalStateException ex) {
                    handleClientDisconnect("推送" + label + "失败", ex);
                }
            }
        }

        private void cancelHeartbeat() {
            ScheduledFuture<?> future = heartbeatFutureRef.getAndSet(null);
            if (future != null) {
                future.cancel(false);
            }
        }

        private void cancelUpstream() {
            StreamingHandle handle = streamingHandleRef.get();
            if (handle != null) {
                cancelStreamingHandle(handle);
            }
        }

        private void cancelStreamingHandle(StreamingHandle handle) {
            try {
                if (!handle.isCancelled()) {
                    handle.cancel();
                }
            } catch (Exception ex) {
                log.debug("[AI-SSE] 取消上游流句柄异常 sessionId={}: {}", sessionId, ex.getMessage());
            }
        }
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
