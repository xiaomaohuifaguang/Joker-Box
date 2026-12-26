package com.cat.simple.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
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
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.util.SecurityUtils;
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
import com.cat.simple.ai.model.convert.AiConvert;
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
import com.cat.simple.ai.model.vo.ChatChunkVO;
import com.cat.simple.ai.model.vo.ChatFinishedVO;
import com.cat.simple.ai.model.vo.ChatMessageVO;
import com.cat.simple.ai.model.vo.ChatMetaVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
import com.cat.simple.ai.model.vo.ChatStatusVO;
import com.cat.simple.ai.model.vo.ChatStopVO;
import com.cat.simple.ai.model.vo.ChatStoppedVO;
import com.cat.simple.ai.mq.QaVectorProducer;
import com.cat.simple.ai.run.ChatRunEvent;
import com.cat.simple.ai.run.ChatRunStore;
import com.cat.simple.ai.run.ChatRunStreamEntry;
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
import dev.langchain4j.data.message.ChatMessageDeserializer;
import dev.langchain4j.data.message.ChatMessageSerializer;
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
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * AI 对话、会话管理、多模态附件与集群流式续接业务实现。
 * <p>
 * 架构要点：
 * <ul>
 *   <li>采用 MySQL 预落库状态机（{@code STREAMING}/{@code COMPLETED}/{@code FAILED}）+ Redis Stream 集群实时流层；</li>
 *   <li>后台生成任务与客户端 SSE 连接彻底解耦：刷新/断网仅 detach 消费者不中断后台任务，显式 {@link #stopChat} 才跨节点广播取消并清理本轮预插记录；</li>
 *   <li>所有数据库写操作统一使用编程式 {@link TransactionTemplate}，严禁在流式入口加声明式 {@code @Transactional}；</li>
 *   <li>仅当消息到达 {@code COMPLETED} 且正文非空时，在事务 {@code afterCommit} 投递确定性 ID（{@code ansMessage.messageId}）的 QA 向量消息。</li>
 * </ul>
 */
@Slf4j
@Service
public class AiChatServiceImpl implements AiChatService {

    private static final int DEFAULT_TITLE_MAX_LEN = 15;
    private static final int STREAM_READ_BATCH_SIZE = 50;
    private static final Duration STREAM_BLOCK_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration STREAM_TERMINAL_TTL = Duration.ofSeconds(60);
    private static final String ZOMBIE_ERROR_MSG = "服务重启导致响应中断，请重试";
    private static final String CONCURRENT_SESSION_MSG = "当前会话正在生成中，请稍候或先停止";

    static final String SSE_EVENT_META = "meta";
    static final String SSE_EVENT_STATUS = "status";
    static final String SSE_EVENT_FINISHED = "finished";
    static final String SSE_EVENT_STOPPED = "stopped";
    static final String SSE_HEARTBEAT_COMMENT = "ping";

    static final String STAGE_PREPARING = "PREPARING";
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
    private final ChatRunStore chatRunStore;
    private final FileService fileService;
    private final QaVectorProducer qaVectorProducer;
    private final TransactionTemplate transactionTemplate;
    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;
    private final Executor commonTaskExecutor;
    private final Executor aiStreamTaskExecutor;
    private final ScheduledExecutorService sseHeartbeatScheduler;

    private final String nodeId = newUuid();
    private final ConcurrentHashMap<String, LocalRunController> localRuns = new ConcurrentHashMap<>();

    @Autowired
    public AiChatServiceImpl(AiModelService aiModelService,
                             AiSystemPromptService aiSystemPromptService,
                             AiServicesBuilder aiServicesBuilder,
                             ChatSessionMapper chatSessionMapper,
                             ChatMessageMapper chatMessageMapper,
                             DbMemoryStore dbMemoryStore,
                             ChatRunStore chatRunStore,
                             FileService fileService,
                             QaVectorProducer qaVectorProducer,
                             TransactionTemplate transactionTemplate,
                             AiProperties aiProperties,
                             ObjectMapper objectMapper,
                             @Qualifier(ThreadPoolConfig.COMMON_EXECUTOR) Executor commonTaskExecutor,
                             @Qualifier(ThreadPoolConfig.AI_STREAM_EXECUTOR) Executor aiStreamTaskExecutor,
                             @Qualifier(ThreadPoolConfig.SSE_HEARTBEAT_SCHEDULER) ScheduledExecutorService sseHeartbeatScheduler) {
        this.aiModelService = aiModelService;
        this.aiSystemPromptService = aiSystemPromptService;
        this.aiServicesBuilder = aiServicesBuilder;
        this.chatSessionMapper = chatSessionMapper;
        this.chatMessageMapper = chatMessageMapper;
        this.dbMemoryStore = dbMemoryStore;
        this.chatRunStore = chatRunStore;
        this.fileService = fileService;
        this.qaVectorProducer = qaVectorProducer;
        this.transactionTemplate = transactionTemplate;
        this.aiProperties = aiProperties;
        this.objectMapper = objectMapper;
        this.commonTaskExecutor = commonTaskExecutor;
        this.aiStreamTaskExecutor = aiStreamTaskExecutor;
        this.sseHeartbeatScheduler = sseHeartbeatScheduler;
        if (this.chatRunStore != null) {
            this.chatRunStore.subscribeCancel((sessionId, runId) -> cancelLocalRun(runId));
        }
    }

    @Override
    public Object chat(ChatRequestDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getContent())) {
            throw new BaseBusinessException("对话内容不能为空");
        }
        LoginUser loginUser = SecurityUtils.getLoginUser();
        String userId = String.valueOf(loginUser.getUserId());
        LocalDateTime now = LocalDateTime.now();

        // 1. 解析附件元信息与会话归属
        List<FileInfoVO> attachments = resolveAttachments(dto.getFileIds());
        boolean isNewSession = !StringUtils.hasText(dto.getSessionId());
        ChatSessionDO chatSession = resolveOrInitSession(dto, userId, now);

        // 2. 同会话互斥校验（已有会话若存在僵尸 STREAMING 任务自动接管收口）
        if (!isNewSession) {
            ensureNoConcurrentSessionRun(chatSession.getSessionId(), userId);
        }

        // 3. 解析模型、默认系统提示词并构建声明式 AI 服务（流建立前校验失败统一走 JSON 异常）
        AiResolvedModel resolvedModel = resolveModel(dto.getModelId());
        String defaultSystemPrompt = aiSystemPromptService.findPromptTextOrNull(AiConstants.DEFAULT_SYSTEM_PROMPT_ID);
        CatAiService catAiService = aiServicesBuilder.makeAiService(resolvedModel, CatAiService.class, defaultSystemPrompt);

        ChatMessageDO askMessage = new ChatMessageDO()
                .setMessageId(newUuid())
                .setSessionId(chatSession.getSessionId())
                .setRole(ChatRole.USER.name())
                .setContent(dto.getContent())
                .setFiles(attachments)
                .setStatus(ChatMessageStatus.COMPLETED.name())
                .setCreateTime(now)
                .setUpdateTime(now);

        String runId = newUuid();
        ChatMessageDO ansMessage = new ChatMessageDO()
                .setMessageId(newUuid())
                .setSessionId(chatSession.getSessionId())
                .setRole(ChatRole.ASSISTANT.name())
                .setParentMessageId(askMessage.getMessageId())
                .setRunId(runId)
                .setModelId(resolvedModel.getId())
                .setStatus(ChatMessageStatus.STREAMING.name())
                .setCreateTime(now)
                .setUpdateTime(now);

        String askContent = appendDocAttachmentPrompt(dto.getContent(), attachments);
        InvocationParameters invocationParameters = buildInvocationParameters(loginUser);

        if (dto.isStream()) {
            return startStreamingTurn(catAiService, resolvedModel, chatSession, isNewSession,
                    askMessage, ansMessage, runId, askContent, attachments, invocationParameters, userId, false);
        }

        return handleSyncChat(catAiService, resolvedModel, chatSession, isNewSession,
                askMessage, ansMessage, runId, askContent, attachments, invocationParameters, userId, false);
    }

    @Override
    public SseEmitter resumeChat(ChatResumeDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getSessionId())) {
            throw new BaseBusinessException("会话 ID 不能为空");
        }
        String userId = String.valueOf(SecurityUtils.getUserId());
        String sessionId = dto.getSessionId().trim();
        String requestedRunId = StringUtils.hasText(dto.getRunId()) ? dto.getRunId().trim() : null;
        String lastEventId = StringUtils.hasText(dto.getLastEventId()) ? dto.getLastEventId().trim() : null;

        // 优先处理竞态：若新会话刚被 Stop 删除导致 DB 中会话已不存在，但命中 stopped 短标记，走 SSE 单帧 event: stopped 闭环
        ChatSessionDO session = chatSessionMapper.selectOne(new LambdaQueryWrapper<ChatSessionDO>()
                .eq(ChatSessionDO::getSessionId, sessionId)
                .eq(ChatSessionDO::getUserId, userId));
        if (session == null) {
            ChatStoppedVO stoppedMarker = requestedRunId == null ? null : chatRunStore.getStoppedMarker(requestedRunId);
            if (stoppedMarker != null && sessionId.equals(stoppedMarker.getSessionId())) {
                return emitSingleEventAndComplete(SSE_EVENT_STOPPED, stoppedMarker);
            }
            throw new BaseBusinessException("会话 ID 无效或无权访问");
        }

        ChatMessageDO target = locateAssistantMessageForResume(sessionId, requestedRunId);
        if (target == null) {
            ChatStoppedVO stoppedMarker = requestedRunId == null ? null : chatRunStore.getStoppedMarker(requestedRunId);
            if (stoppedMarker != null && sessionId.equals(stoppedMarker.getSessionId())) {
                return emitSingleEventAndComplete(SSE_EVENT_STOPPED, stoppedMarker);
            }
            return emitSingleErrorAndComplete("未找到可续接的对话记录");
        }

        String status = target.getStatus();
        String runId = StringUtils.hasText(target.getRunId()) ? target.getRunId() : requestedRunId;

        // 分支 1 & 2：消息仍处于 STREAMING
        if (ChatMessageStatus.STREAMING.name().equals(status)) {
            if (!StringUtils.hasText(runId) || !chatRunStore.isLeaseAlive(runId)) {
                recoverZombieMessage(sessionId, userId, target);
                return emitSingleErrorAndComplete(ZOMBIE_ERROR_MSG);
            }
            SseEmitter emitter = createSseEmitter(Math.max(10_000L, aiProperties.getSseTimeoutMs()));
            startStreamConsumer(emitter, sessionId, userId, target.getMessageId(), runId, lastEventId);
            return emitter;
        }

        // 分支 3：消息已 COMPLETED
        if (!StringUtils.hasText(status) || ChatMessageStatus.COMPLETED.name().equals(status)) {
            if (StringUtils.hasText(lastEventId) && StringUtils.hasText(runId) && chatRunStore.hasStream(runId)) {
                List<ChatRunStreamEntry> firstBatch = chatRunStore.readEvents(
                        runId, lastEventId, STREAM_READ_BATCH_SIZE, Duration.ZERO);
                if (!firstBatch.isEmpty()) {
                    return emitTailEntriesAndComplete(sessionId, target.getMessageId(), runId, firstBatch);
                }
            }
            SseEmitter emitter = createSseEmitter(Math.max(10_000L, aiProperties.getSseTimeoutMs()));
            try {
                ChatFinishedVO finished = AiConvert.INSTANCE.toChatFinishedVO(target);
                emitter.send(SseEmitter.event().name(SSE_EVENT_FINISHED).data(finished, MediaType.APPLICATION_JSON));
                emitter.send(SseEmitter.event().data(HttpResult.back("[DONE]"), MediaType.APPLICATION_JSON));
                emitter.complete();
            } catch (IOException | IllegalStateException ex) {
                log.warn("[AI-SSE] 续接推送已完工帧失败 sessionId={}: {}", sessionId, ex.getMessage());
            }
            return emitter;
        }

        // 分支 4：消息已 FAILED
        if (ChatMessageStatus.FAILED.name().equals(status)) {
            String errMsg = StringUtils.hasText(target.getErrorMsg())
                    ? target.getErrorMsg()
                    : "AI 服务响应异常，请稍后重试";
            return emitSingleErrorAndComplete(errMsg);
        }

        // 分支 5：命中已 Stop 标记
        ChatStoppedVO stoppedMarker = StringUtils.hasText(runId) ? chatRunStore.getStoppedMarker(runId) : null;
        if (stoppedMarker != null) {
            return emitSingleEventAndComplete(SSE_EVENT_STOPPED, stoppedMarker);
        }
        return emitSingleErrorAndComplete("对话状态已结束");
    }

    @Override
    public ChatStopVO stopChat(ChatStopDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getSessionId())) {
            throw new BaseBusinessException("会话 ID 不能为空");
        }
        String userId = String.valueOf(SecurityUtils.getUserId());
        String sessionId = dto.getSessionId().trim();
        String requestedRunId = StringUtils.hasText(dto.getRunId()) ? dto.getRunId().trim() : null;

        ChatSessionDO session = chatSessionMapper.selectOne(new LambdaQueryWrapper<ChatSessionDO>()
                .eq(ChatSessionDO::getSessionId, sessionId)
                .eq(ChatSessionDO::getUserId, userId));
        if (session == null) {
            ChatStoppedVO marker = requestedRunId == null ? null : chatRunStore.getStoppedMarker(requestedRunId);
            if (marker != null && sessionId.equals(marker.getSessionId())) {
                return toStopVO(marker, true);
            }
            throw new BaseBusinessException("会话 ID 无效或无权访问");
        }

        ChatMessageDO streamingAns = locateStreamingAssistantMessage(sessionId, requestedRunId);
        if (streamingAns == null) {
            ChatStoppedVO marker = requestedRunId == null ? null : chatRunStore.getStoppedMarker(requestedRunId);
            if (marker != null && sessionId.equals(marker.getSessionId())) {
                return toStopVO(marker, true);
            }
            return new ChatStopVO().setStopped(false).setSessionId(sessionId);
        }

        String runId = StringUtils.hasText(streamingAns.getRunId()) ? streamingAns.getRunId() : requestedRunId;
        if (StringUtils.hasText(runId)) {
            chatRunStore.markCancelled(runId);
            chatRunStore.publishCancel(sessionId, runId);
            cancelLocalRun(runId);
        }

        boolean claimed = !StringUtils.hasText(runId)
                || chatRunStore.tryClaimFinalize(runId, ChatMessageStatus.STOPPED.name());
        if (!claimed) {
            ChatStoppedVO marker = chatRunStore.getStoppedMarker(runId);
            if (marker != null) {
                return toStopVO(marker, true);
            }
            return new ChatStopVO().setStopped(false).setSessionId(sessionId);
        }

        // 口径 1-A：删除本轮预插的 USER + ASSISTANT 消息；新会话若变空则同步删除空会话
        boolean sessionDeleted = deleteStoppedTurnInTx(sessionId, streamingAns);

        // 回滚或清理多轮记忆（不立刻删快照，防止并发中的 chatStream 刚写入 UserMessage 后无法补回滚；快照自带 30m TTL）
        if (sessionDeleted) {
            deleteSessionMemoryQuietly(sessionId);
            if (StringUtils.hasText(runId)) {
                chatRunStore.deleteMemorySnapshot(runId);
            }
        } else {
            restoreMemoryFromRunSnapshot(sessionId, runId, false);
        }

        ChatStoppedVO stoppedVO = new ChatStoppedVO()
                .setSessionId(sessionId)
                .setMessageId(streamingAns.getMessageId())
                .setParentMessageId(streamingAns.getParentMessageId())
                .setRunId(runId)
                .setSessionDeleted(sessionDeleted);

        if (StringUtils.hasText(runId)) {
            chatRunStore.saveStoppedMarker(runId, stoppedVO);
            chatRunStore.appendEvent(runId, ChatRunEvent.stopped(writeJsonQuietly(stoppedVO)));
            chatRunStore.shortenStreamTtl(runId, STREAM_TERMINAL_TTL);
            chatRunStore.releaseSessionRun(sessionId, userId, runId);
        }
        return toStopVO(stoppedVO, true);
    }

    @Override
    public Object retryChat(ChatRetryDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getSessionId()) || !StringUtils.hasText(dto.getMessageId())) {
            throw new BaseBusinessException("会话 ID 与消息 ID 不能为空");
        }
        LoginUser loginUser = SecurityUtils.getLoginUser();
        String userId = String.valueOf(loginUser.getUserId());
        String sessionId = dto.getSessionId().trim();
        String targetMessageId = dto.getMessageId().trim();

        ChatSessionDO chatSession = requireOwnedSession(sessionId, userId);
        ensureNoConcurrentSessionRun(sessionId, userId);

        // 明确边界：仅允许重试当前会话最新一条（末尾）且 status = FAILED 的助手消息
        ChatMessageDO latestMsg = chatMessageMapper.selectOne(new LambdaQueryWrapper<ChatMessageDO>()
                .eq(ChatMessageDO::getSessionId, sessionId)
                .orderByDesc(ChatMessageDO::getId)
                .last("LIMIT 1"));
        if (latestMsg == null
                || !targetMessageId.equals(latestMsg.getMessageId())
                || !ChatRole.ASSISTANT.name().equals(latestMsg.getRole())
                || !ChatMessageStatus.FAILED.name().equals(latestMsg.getStatus())) {
            throw new BaseBusinessException("仅支持重试当前会话最新一条失败消息");
        }

        if (!StringUtils.hasText(latestMsg.getParentMessageId())) {
            throw new BaseBusinessException("原提问消息关联缺失，无法重试");
        }
        ChatMessageDO askMessage = chatMessageMapper.selectOne(new LambdaQueryWrapper<ChatMessageDO>()
                .eq(ChatMessageDO::getSessionId, sessionId)
                .eq(ChatMessageDO::getMessageId, latestMsg.getParentMessageId()));
        if (askMessage == null) {
            throw new BaseBusinessException("原提问消息不存在，无法重试");
        }

        // 模型优先级：本次新选 modelId > 原失败消息 modelId > 默认 CHAT 模型
        String effectiveModelId = StringUtils.hasText(dto.getModelId()) ? dto.getModelId() : latestMsg.getModelId();
        AiResolvedModel resolvedModel = resolveModel(effectiveModelId);
        String defaultSystemPrompt = aiSystemPromptService.findPromptTextOrNull(AiConstants.DEFAULT_SYSTEM_PROMPT_ID);
        CatAiService catAiService = aiServicesBuilder.makeAiService(resolvedModel, CatAiService.class, defaultSystemPrompt);

        List<FileInfoVO> attachments = askMessage.getFiles() == null ? Collections.emptyList() : askMessage.getFiles();
        String askContent = appendDocAttachmentPrompt(askMessage.getContent(), attachments);
        InvocationParameters invocationParameters = buildInvocationParameters(loginUser);

        LocalDateTime now = LocalDateTime.now();
        String runId = newUuid();
        latestMsg.setModelId(resolvedModel.getId())
                .setRunId(runId)
                .setStatus(ChatMessageStatus.STREAMING.name())
                .setErrorMsg(null)
                .setContent(null)
                .setReasonContent(null)
                .setTokenCount(null)
                .setUpdateTime(now);

        if (dto.isStream()) {
            return startStreamingTurn(catAiService, resolvedModel, chatSession, false,
                    askMessage, latestMsg, runId, askContent, attachments, invocationParameters, userId, true);
        }

        return handleSyncChat(catAiService, resolvedModel, chatSession, false,
                askMessage, latestMsg, runId, askContent, attachments, invocationParameters, userId, true);
    }

    @Override
    public List<ChatActiveRunVO> activeRuns() {
        String userId = String.valueOf(SecurityUtils.getUserId());
        return chatRunStore == null ? Collections.emptyList() : chatRunStore.listActiveRuns(userId);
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
        PageResult<ChatSessionVO> result = PageUtils.toPageResult(page, AiConvert.INSTANCE::toChatSessionVO);
        hydrateGeneratingFlag(userId, result.getRecords());
        return result;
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
        hydrateGeneratingFlag(userId, records);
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
        List<ChatMessageVO> records = toReversedMessageVOs(fetched, limit);
        String nextCursor = hasMore ? CursorCodec.encodeId(records.getFirst().getId()) : null;
        return CursorResult.of(records, hasMore, nextCursor, size);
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

    // ==================== 核心流式预落库、后台生产与跨节点消费 ====================

    private SseEmitter startStreamingTurn(CatAiService catAiService,
                                          AiResolvedModel resolvedModel,
                                          ChatSessionDO chatSession,
                                          boolean isNewSession,
                                          ChatMessageDO askMessage,
                                          ChatMessageDO ansMessage,
                                          String runId,
                                          String askContent,
                                          List<FileInfoVO> attachments,
                                          InvocationParameters invocationParameters,
                                          String userId,
                                          boolean isRetry) {
        String sessionId = chatSession.getSessionId();
        LocalDateTime now = ansMessage.getUpdateTime() != null ? ansMessage.getUpdateTime() : LocalDateTime.now();
        ChatActiveRunVO activeSummary = acquireAndPrePersistRun(
                chatSession, isNewSession, askMessage, ansMessage, runId, resolvedModel.getId(), now, userId, isRetry);

        // 后台独立启动生成任务（完全解耦于 HTTP 连接，刷新/切走绝不中断）
        launchBackgroundStreamRun(catAiService, resolvedModel, chatSession, isNewSession,
                askMessage, ansMessage, runId, askContent, attachments, invocationParameters, userId, activeSummary);

        // 建连即推送 event: meta（附带已落库 title/askMessageId/messageId/runId）并挂载 Redis Stream 消费者
        SseEmitter emitter = createSseEmitter(Math.max(10_000L, aiProperties.getSseTimeoutMs()));
        try {
            ChatMetaVO meta = new ChatMetaVO()
                    .setSessionId(sessionId)
                    .setAskMessageId(askMessage.getMessageId())
                    .setMessageId(ansMessage.getMessageId())
                    .setRunId(runId)
                    .setNewSession(isNewSession)
                    .setTitle(chatSession.getTitle());
            emitter.send(SseEmitter.event().name(SSE_EVENT_META).data(meta, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException ex) {
            log.warn("[AI-SSE] 推送元信息首帧失败（客户端已断开，后台任务继续运行）sessionId={}, runId={}: {}",
                    sessionId, runId, ex.getMessage());
            return emitter;
        }

        startStreamConsumer(emitter, sessionId, userId, ansMessage.getMessageId(), runId, null);
        return emitter;
    }

    private void launchBackgroundStreamRun(CatAiService catAiService,
                                           AiResolvedModel resolvedModel,
                                           ChatSessionDO chatSession,
                                           boolean isNewSession,
                                           ChatMessageDO askMessage,
                                           ChatMessageDO ansMessage,
                                           String runId,
                                           String askContent,
                                           List<FileInfoVO> attachments,
                                           InvocationParameters invocationParameters,
                                           String userId,
                                           ChatActiveRunVO activeSummary) {
        String sessionId = chatSession.getSessionId();
        String messageId = ansMessage.getMessageId();
        String traceId = MDC.get(TraceIdFilter.MDC_KEY);
        Duration leaseTtl = resolveLeaseTtl();

        LocalRunController controller = new LocalRunController(runId);
        localRuns.put(runId, controller);

        // 增量微批缓冲与全量快照缓冲
        DeltaBuffer deltaBuffer = new DeltaBuffer(runId, messageId, sessionId);

        // 1. 定时续期执行节点租约（每 lease/3 续一次，catch 保护避免单次抖动终止周期调度）
        scheduleLeaseRenewal(controller, sessionId, runId, traceId, leaseTtl);
        if (sseHeartbeatScheduler != null) {
            // 2. 微批合并定时刷入 Redis Stream
            long coalesceMs = aiProperties.getRunStreamCoalesceMs();
            if (coalesceMs > 0L) {
                controller.setCoalesceFuture(sseHeartbeatScheduler.scheduleAtFixedRate(
                        () -> runWithTraceId(traceId, () -> {
                            try {
                                if (!controller.isStopped()) {
                                    deltaBuffer.flushPendingToStream();
                                }
                            } catch (Exception ex) {
                                log.warn("[AI-Run] 刷入 Stream 微批异常 sessionId={}, runId={}: {}",
                                        sessionId, runId, ex.getMessage());
                            }
                        }),
                        coalesceMs, coalesceMs, TimeUnit.MILLISECONDS));
            }

            // 3. 周期向 MySQL 刷盘已生成快照（防长回复节点崩溃丢大段内容）
            long dbFlushMs = aiProperties.getRunDbFlushIntervalMs();
            if (dbFlushMs > 0L) {
                controller.setDbSnapshotFuture(sseHeartbeatScheduler.scheduleAtFixedRate(
                        () -> runWithTraceId(traceId, () -> {
                            try {
                                if (!controller.isStopped() && !chatRunStore.isCancelled(runId)) {
                                    deltaBuffer.flushSnapshotToDbIfDirty();
                                }
                            } catch (Exception ex) {
                                log.warn("[AI-Run] 周期刷盘快照异常 sessionId={}, runId={}: {}",
                                        sessionId, runId, ex.getMessage());
                            }
                        }),
                        dbFlushMs, dbFlushMs, TimeUnit.MILLISECONDS));
            }

            // 4. 后台任务最大总时长保护（与 sseTimeoutMs 对齐，防上游极端无限挂死）
            long maxRunMs = Math.max(10_000L, aiProperties.getSseTimeoutMs());
            controller.setTimeoutFuture(sseHeartbeatScheduler.schedule(
                    () -> runWithTraceId(traceId, () -> {
                        try {
                            if (!controller.isStopped() && !chatRunStore.isCancelled(runId)) {
                                log.warn("[AI-Run] 后台生成总时长超时 sessionId={}, runId={}", sessionId, runId);
                                controller.cancelLocally();
                                deltaBuffer.flushPendingToStream();
                                finalizeRunFailed(chatSession, userId, ansMessage, runId,
                                        deltaBuffer.snapshotContent(), deltaBuffer.snapshotThinking(),
                                        "对话响应超时，请稍后重试", controller);
                            }
                        } catch (Exception ex) {
                            log.warn("[AI-Run] 处理后台超时收口异常 sessionId={}, runId={}: {}",
                                    sessionId, runId, ex.getMessage());
                        }
                    }),
                    maxRunMs, TimeUnit.MILLISECONDS));
        }

        Runnable workerTask = () -> runWithTraceId(traceId, () -> {
            try {
                if (isRunCancelled(runId, controller)) {
                    cleanupLocalRun(runId, controller);
                    return;
                }

                // 附件图片读取与 Base64 编码
                List<Content> imageContents = Collections.emptyList();
                if (hasReadableImages(resolvedModel, attachments)) {
                    publishStageStatus(runId, userId, sessionId, activeSummary,
                            STAGE_READING_ATTACHMENTS, "正在读取图片附件…", null);
                    imageContents = buildImageContents(resolvedModel, attachments);
                }
                if (isRunCancelled(runId, controller)) {
                    cleanupLocalRun(runId, controller);
                    return;
                }

                // 发起模型调用前将当前 DbMemoryStore 快照写入 Redis，支撑跨节点 Stop / 宕机接管回滚
                snapshotMemoryToRedis(sessionId, runId, isNewSession);

                publishStageStatus(runId, userId, sessionId, activeSummary,
                        STAGE_WAITING_MODEL, "正在等待模型响应…", resolvedModel.getModel());

                TokenStream tokenStream = catAiService.chatStream(
                        sessionId, askContent, imageContents, invocationParameters);

                tokenStream
                        .beforeToolExecution(beforeTool -> runWithTraceId(traceId, () -> {
                            if (isRunCancelled(runId, controller)) {
                                return;
                            }
                            deltaBuffer.flushPendingToStream();
                            emitToolStartStatus(runId, userId, sessionId, activeSummary,
                                    beforeTool.request(), attachments);
                        }))
                        .onToolExecuted(exec -> runWithTraceId(traceId, () -> {
                            log.info("[AI-Tool] 工具执行完成 sessionId={}, runId={}, request={}",
                                    sessionId, runId, exec.request());
                            if (!isRunCancelled(runId, controller)) {
                                publishStageStatus(runId, userId, sessionId, activeSummary,
                                        STAGE_WAITING_MODEL, "正在等待模型响应…", resolvedModel.getModel());
                            }
                        }))
                        .onPartialThinkingWithContext((partialThinking, ctx) -> runWithTraceId(traceId, () -> {
                            if (!controller.registerAndCheckActive(ctx == null ? null : ctx.streamingHandle())
                                    || chatRunStore.isCancelled(runId)) {
                                controller.cancelLocally();
                                return;
                            }
                            deltaBuffer.appendThinking(partialThinking.text(), aiProperties.getRunStreamCoalesceMs() <= 0L);
                        }))
                        .onPartialResponseWithContext((partialResponse, ctx) -> runWithTraceId(traceId, () -> {
                            if (!controller.registerAndCheckActive(ctx == null ? null : ctx.streamingHandle())
                                    || chatRunStore.isCancelled(runId)) {
                                controller.cancelLocally();
                                return;
                            }
                            deltaBuffer.appendContent(partialResponse.text(), aiProperties.getRunStreamCoalesceMs() <= 0L);
                        }))
                        .onCompleteResponse(response -> runWithTraceId(traceId, () -> {
                            deltaBuffer.flushPendingToStream();
                            if (isRunCancelled(runId, controller)) {
                                log.info("[AI-Run] 任务已取消，忽略完成回调 sessionId={}, runId={}", sessionId, runId);
                                restoreMemoryIfSessionIdle(sessionId, runId);
                                cleanupLocalRun(runId, controller);
                                return;
                            }
                            finalizeRunCompleted(chatSession, userId, askMessage, ansMessage, runId,
                                    response, deltaBuffer, controller);
                        }))
                        .onError(throwable -> runWithTraceId(traceId, () -> {
                            deltaBuffer.flushPendingToStream();
                            if (isRunCancelled(runId, controller)) {
                                log.info("[AI-Run] 任务已主动停止，上游流中止 sessionId={}, runId={}", sessionId, runId);
                                restoreMemoryIfSessionIdle(sessionId, runId);
                                cleanupLocalRun(runId, controller);
                                return;
                            }
                            log.error("[AI-Run] 后台流式生成异常 sessionId={}, runId={}, messageId={}",
                                    sessionId, runId, messageId, throwable);
                            finalizeRunFailed(chatSession, userId, ansMessage, runId,
                                    deltaBuffer.snapshotContent(), deltaBuffer.snapshotThinking(),
                                    resolveStreamErrorMessage(throwable), controller);
                        }))
                        .start();
            } catch (Throwable ex) {
                deltaBuffer.flushPendingToStream();
                if (isRunCancelled(runId, controller)) {
                    restoreMemoryIfSessionIdle(sessionId, runId);
                    cleanupLocalRun(runId, controller);
                    return;
                }
                log.error("[AI-Run] 后台流式初始化异常 sessionId={}, runId={}", sessionId, runId, ex);
                finalizeRunFailed(chatSession, userId, ansMessage, runId,
                        deltaBuffer.snapshotContent(), deltaBuffer.snapshotThinking(),
                        resolveStreamErrorMessage(ex), controller);
            }
        });

        if (commonTaskExecutor != null) {
            commonTaskExecutor.execute(workerTask);
        } else {
            workerTask.run();
        }
    }

    private void finalizeRunCompleted(ChatSessionDO chatSession,
                                      String userId,
                                      ChatMessageDO askMessage,
                                      ChatMessageDO ansMessage,
                                      String runId,
                                      ChatResponse response,
                                      DeltaBuffer deltaBuffer,
                                      LocalRunController controller) {
        String sessionId = chatSession.getSessionId();
        if (!chatRunStore.tryClaimFinalize(runId, ChatMessageStatus.COMPLETED.name())) {
            cleanupLocalRun(runId, controller);
            return;
        }
        try {
            fillAssistantMessage(ansMessage, response, deltaBuffer.snapshotContent(), deltaBuffer.snapshotThinking());
            LocalDateTime finishTime = ansMessage.getUpdateTime() != null
                    ? ansMessage.getUpdateTime()
                    : LocalDateTime.now();
            ansMessage.setStatus(ChatMessageStatus.COMPLETED.name())
                    .setErrorMsg(null)
                    .setUpdateTime(finishTime);

            persistCompletedTurnAndDispatchQa(chatSession, askMessage, ansMessage, finishTime);

            chatRunStore.appendEvent(runId, ChatRunEvent.done());
            chatRunStore.shortenStreamTtl(runId, STREAM_TERMINAL_TTL);
            chatRunStore.deleteMemorySnapshot(runId);
        } finally {
            chatRunStore.releaseSessionRun(sessionId, userId, runId);
            cleanupLocalRun(runId, controller);
        }
    }

    private void finalizeRunFailed(ChatSessionDO chatSession,
                                   String userId,
                                   ChatMessageDO ansMessage,
                                   String runId,
                                   String partialContent,
                                   String partialThinking,
                                   String errorMessage,
                                   LocalRunController controller) {
        String sessionId = chatSession.getSessionId();
        if (!chatRunStore.tryClaimFinalize(runId, ChatMessageStatus.FAILED.name())) {
            cleanupLocalRun(runId, controller);
            return;
        }
        try {
            LocalDateTime finishTime = LocalDateTime.now();
            String safeError = truncateErrorMsg(errorMessage);
            executeInTx(() -> {
                touchSessionUpdateTime(sessionId, finishTime);
                LambdaUpdateWrapper<ChatMessageDO> update = new LambdaUpdateWrapper<ChatMessageDO>()
                        .eq(ChatMessageDO::getMessageId, ansMessage.getMessageId())
                        .set(ChatMessageDO::getStatus, ChatMessageStatus.FAILED.name())
                        .set(ChatMessageDO::getErrorMsg, safeError)
                        .set(ChatMessageDO::getUpdateTime, finishTime);
                if (StringUtils.hasText(partialContent)) {
                    update.set(ChatMessageDO::getContent, partialContent);
                }
                if (StringUtils.hasText(partialThinking)) {
                    update.set(ChatMessageDO::getReasonContent, partialThinking);
                }
                chatMessageMapper.update(null, update);
            });

            restoreMemoryFromRunSnapshot(sessionId, runId, true);
            chatRunStore.appendEvent(runId, ChatRunEvent.error(safeError));
            chatRunStore.shortenStreamTtl(runId, STREAM_TERMINAL_TTL);
        } finally {
            chatRunStore.releaseSessionRun(sessionId, userId, runId);
            cleanupLocalRun(runId, controller);
        }
    }

    /**
     * SSE 流式消费者：从 Redis Stream 持续读取增量并推送给当前 HTTP 连接。
     * 注意：客户端断开/超时仅设置 {@code detached=true} 退出消费循环，绝不取消后台生成任务。
     */
    private void startStreamConsumer(SseEmitter emitter,
                                     String sessionId,
                                     String userId,
                                     String messageId,
                                     String runId,
                                     String initialLastEventId) {
        String traceId = MDC.get(TraceIdFilter.MDC_KEY);
        AtomicBoolean detached = new AtomicBoolean(false);
        emitter.onCompletion(() -> detached.set(true));
        emitter.onTimeout(() -> detached.set(true));
        emitter.onError(ex -> detached.set(true));

        Runnable consumerTask = () -> runWithTraceId(traceId, () -> {
            String cursor = initialLastEventId;
            long heartbeatIntervalMs = aiProperties.getSseHeartbeatIntervalMs();
            long lastEmitMillis = System.currentTimeMillis();
            long maxWaitDeadline = System.currentTimeMillis() + Math.max(10_000L, aiProperties.getSseTimeoutMs());

            while (!detached.get()) {
                if (System.currentTimeMillis() > maxWaitDeadline) {
                    sendSseErrorAndCompleteQuietly(emitter, "对话响应超时，请稍后重试", detached);
                    return;
                }

                List<ChatRunStreamEntry> entries = chatRunStore.readEvents(
                        runId, cursor, STREAM_READ_BATCH_SIZE, STREAM_BLOCK_TIMEOUT);
                if (!entries.isEmpty()) {
                    for (ChatRunStreamEntry entry : entries) {
                        if (detached.get()) {
                            return;
                        }
                        cursor = entry.entryId();
                        lastEmitMillis = System.currentTimeMillis();
                        boolean terminal = emitStreamEntry(emitter, sessionId, messageId, entry, detached);
                        if (terminal || detached.get()) {
                            return;
                        }
                    }
                    continue;
                }

                // 空闲周期：检查心跳
                long nowMs = System.currentTimeMillis();
                if (heartbeatIntervalMs > 0L && nowMs - lastEmitMillis >= heartbeatIntervalMs) {
                    if (!sendHeartbeat(emitter, sessionId, runId, detached)) {
                        return;
                    }
                    lastEmitMillis = nowMs;
                }

                // 空闲周期：检查节点租约是否仍存活，若租约已失效则先循环排空剩余 Stream，再校验 DB 状态或接管僵尸任务
                if (!chatRunStore.isLeaseAlive(runId)) {
                    while (!detached.get()) {
                        List<ChatRunStreamEntry> drain = chatRunStore.readEvents(
                                runId, cursor, STREAM_READ_BATCH_SIZE, Duration.ZERO);
                        if (drain.isEmpty()) {
                            break;
                        }
                        for (ChatRunStreamEntry entry : drain) {
                            cursor = entry.entryId();
                            boolean terminal = emitStreamEntry(emitter, sessionId, messageId, entry, detached);
                            if (terminal || detached.get()) {
                                return;
                            }
                        }
                    }
                    handleMissingLeaseForConsumer(emitter, sessionId, userId, messageId, runId, detached);
                    return;
                }
            }
        });

        if (aiStreamTaskExecutor != null) {
            aiStreamTaskExecutor.execute(consumerTask);
        } else {
            consumerTask.run();
        }
    }

    private boolean emitStreamEntry(SseEmitter emitter,
                                    String sessionId,
                                    String messageId,
                                    ChatRunStreamEntry entry,
                                    AtomicBoolean detached) {
        ChatRunEvent event = entry.event();
        String entryId = entry.entryId();
        try {
            switch (event.type()) {
                case ChatRunEvent.TYPE_STATUS -> {
                    ChatStatusVO statusVO = readJsonQuietly(event.payload(), ChatStatusVO.class);
                    if (statusVO != null) {
                        emitter.send(SseEmitter.event()
                                .id(entryId)
                                .name(SSE_EVENT_STATUS)
                                .data(statusVO, MediaType.APPLICATION_JSON));
                    }
                    return false;
                }
                case ChatRunEvent.TYPE_THINKING -> {
                    ChatChunkVO chunk = new ChatChunkVO()
                            .setSessionId(sessionId)
                            .setMessageId(messageId)
                            .setReasonContent(event.payload());
                    emitter.send(SseEmitter.event()
                            .id(entryId)
                            .data(HttpResult.back(chunk), MediaType.APPLICATION_JSON));
                    return false;
                }
                case ChatRunEvent.TYPE_CONTENT -> {
                    ChatChunkVO chunk = new ChatChunkVO()
                            .setSessionId(sessionId)
                            .setMessageId(messageId)
                            .setContent(event.payload());
                    emitter.send(SseEmitter.event()
                            .id(entryId)
                            .data(HttpResult.back(chunk), MediaType.APPLICATION_JSON));
                    return false;
                }
                case ChatRunEvent.TYPE_DONE -> {
                    emitter.send(SseEmitter.event()
                            .id(entryId)
                            .data(HttpResult.back("[DONE]"), MediaType.APPLICATION_JSON));
                    emitter.complete();
                    detached.set(true);
                    return true;
                }
                case ChatRunEvent.TYPE_ERROR -> {
                    emitter.send(SseEmitter.event()
                            .id(entryId)
                            .data(HttpResult.back(HttpResultStatus.ERROR.code(), null, event.payload()),
                                    MediaType.APPLICATION_JSON));
                    emitter.complete();
                    detached.set(true);
                    return true;
                }
                case ChatRunEvent.TYPE_STOPPED -> {
                    ChatStoppedVO stoppedVO = readJsonQuietly(event.payload(), ChatStoppedVO.class);
                    if (stoppedVO != null) {
                        emitter.send(SseEmitter.event()
                                .id(entryId)
                                .name(SSE_EVENT_STOPPED)
                                .data(stoppedVO, MediaType.APPLICATION_JSON));
                    }
                    emitter.complete();
                    detached.set(true);
                    return true;
                }
                default -> {
                    return false;
                }
            }
        } catch (IOException | IllegalStateException ex) {
            if (detached.compareAndSet(false, true)) {
                log.info("[AI-SSE] 订阅客户端已断开（仅摘除订阅，后台任务继续运行）sessionId={}, messageId={}: {}",
                        sessionId, messageId, ex.getMessage());
            }
            return true;
        }
    }

    private boolean sendHeartbeat(SseEmitter emitter, String sessionId, String runId, AtomicBoolean detached) {
        try {
            emitter.send(SseEmitter.event().comment(SSE_HEARTBEAT_COMMENT));
            return true;
        } catch (IOException | IllegalStateException ex) {
            if (detached.compareAndSet(false, true)) {
                log.info("[AI-SSE] 心跳检测到客户端已断开（仅摘除订阅，后台任务继续运行）sessionId={}, runId={}: {}",
                        sessionId, runId, ex.getMessage());
            }
            return false;
        }
    }

    private void handleMissingLeaseForConsumer(SseEmitter emitter,
                                               String sessionId,
                                               String userId,
                                               String messageId,
                                               String runId,
                                               AtomicBoolean detached) {
        ChatStoppedVO stoppedMarker = chatRunStore.getStoppedMarker(runId);
        if (stoppedMarker != null) {
            try {
                emitter.send(SseEmitter.event().name(SSE_EVENT_STOPPED).data(stoppedMarker, MediaType.APPLICATION_JSON));
                emitter.complete();
            } catch (IOException | IllegalStateException ignored) {
                // 客户端已断
            } finally {
                detached.set(true);
            }
            return;
        }

        ChatMessageDO latest = chatMessageMapper.selectOne(new LambdaQueryWrapper<ChatMessageDO>()
                .eq(ChatMessageDO::getMessageId, messageId));
        if (latest == null) {
            sendSseErrorAndCompleteQuietly(emitter, "对话任务已终止", detached);
            return;
        }
        if (ChatMessageStatus.COMPLETED.name().equals(latest.getStatus())) {
            try {
                ChatFinishedVO finished = AiConvert.INSTANCE.toChatFinishedVO(latest);
                emitter.send(SseEmitter.event().name(SSE_EVENT_FINISHED).data(finished, MediaType.APPLICATION_JSON));
                emitter.send(SseEmitter.event().data(HttpResult.back("[DONE]"), MediaType.APPLICATION_JSON));
                emitter.complete();
            } catch (IOException | IllegalStateException ignored) {
                // 客户端已断
            } finally {
                detached.set(true);
            }
            return;
        }
        if (ChatMessageStatus.FAILED.name().equals(latest.getStatus())) {
            String msg = StringUtils.hasText(latest.getErrorMsg()) ? latest.getErrorMsg() : "AI 服务响应异常，请稍后重试";
            sendSseErrorAndCompleteQuietly(emitter, msg, detached);
            return;
        }
        // DB 仍为 STREAMING 且租约已过期 -> 判定原节点宕机，接管收口为 FAILED
        recoverZombieMessage(sessionId, userId, latest);
        sendSseErrorAndCompleteQuietly(emitter, ZOMBIE_ERROR_MSG, detached);
    }

    // ==================== 并发互斥、僵尸任务接管、同步分支与记忆管理 ====================

    private void ensureNoConcurrentSessionRun(String sessionId, String userId) {
        if (chatRunStore != null) {
            String activeRunId = chatRunStore.getActiveRunId(sessionId);
            if (StringUtils.hasText(activeRunId)) {
                if (chatRunStore.isLeaseAlive(activeRunId)) {
                    throw new BaseBusinessException(CONCURRENT_SESSION_MSG);
                }
                ChatMessageDO zombie = locateStreamingAssistantMessage(sessionId, activeRunId);
                if (zombie != null) {
                    recoverZombieMessage(sessionId, userId, zombie);
                } else {
                    chatRunStore.releaseSessionRun(sessionId, userId, activeRunId);
                }
            }
        }

        // 兜底检查 DB 中是否存在遗留的 STREAMING 助手消息（如 Redis 重启丢失状态）
        ChatMessageDO dbStreaming = locateStreamingAssistantMessage(sessionId, null);
        if (dbStreaming != null) {
            String runId = dbStreaming.getRunId();
            if (StringUtils.hasText(runId) && chatRunStore != null && chatRunStore.isLeaseAlive(runId)) {
                throw new BaseBusinessException(CONCURRENT_SESSION_MSG);
            }
            recoverZombieMessage(sessionId, userId, dbStreaming);
        }
    }

    private void recoverZombieMessage(String sessionId, String userId, ChatMessageDO zombieMsg) {
        String runId = zombieMsg.getRunId();
        boolean claimed = !StringUtils.hasText(runId)
                || chatRunStore.tryClaimFinalize(runId, ChatMessageStatus.FAILED.name());
        if (!claimed) {
            return;
        }
        log.warn("[AI-Run] 检测到执行节点租约过期，自动接管收口僵尸任务 sessionId={}, messageId={}, runId={}",
                sessionId, zombieMsg.getMessageId(), runId);
        LocalDateTime now = LocalDateTime.now();
        executeInTx(() -> chatMessageMapper.update(null, new LambdaUpdateWrapper<ChatMessageDO>()
                .eq(ChatMessageDO::getMessageId, zombieMsg.getMessageId())
                .eq(ChatMessageDO::getStatus, ChatMessageStatus.STREAMING.name())
                .set(ChatMessageDO::getStatus, ChatMessageStatus.FAILED.name())
                .set(ChatMessageDO::getErrorMsg, ZOMBIE_ERROR_MSG)
                .set(ChatMessageDO::getUpdateTime, now)));
        restoreMemoryFromRunSnapshot(sessionId, runId, true);
        if (StringUtils.hasText(runId)) {
            chatRunStore.appendEvent(runId, ChatRunEvent.error(ZOMBIE_ERROR_MSG));
            chatRunStore.shortenStreamTtl(runId, STREAM_TERMINAL_TTL);
            chatRunStore.releaseSessionRun(sessionId, userId, runId);
        }
    }

    /**
     * 非流式同步对话：与流式分支统一纳入「集群占位 + 预落库 STREAMING 状态机 + 租约续期 + 可续接/可 Stop/失败落 FAILED」全生命周期。
     * <p>
     * 非流式请求期间，{@code GET /ai/completions/chat/activeRuns} 与侧边栏 {@code generating} 均能正常展示生成中；
     * 若用户中途刷新页面并调用 {@code chat/resume}，也会在同步生成完成后自动收到完整结果与 {@code [DONE]}。
     */
    private HttpResult<ChatMessageVO> handleSyncChat(CatAiService catAiService,
                                                     AiResolvedModel resolvedModel,
                                                     ChatSessionDO chatSession,
                                                     boolean isNewSession,
                                                     ChatMessageDO askMessage,
                                                     ChatMessageDO ansMessage,
                                                     String runId,
                                                     String askContent,
                                                     List<FileInfoVO> attachments,
                                                     InvocationParameters invocationParameters,
                                                     String userId,
                                                     boolean isRetry) {
        String sessionId = chatSession.getSessionId();
        LocalDateTime now = ansMessage.getUpdateTime() != null ? ansMessage.getUpdateTime() : LocalDateTime.now();
        Duration leaseTtl = resolveLeaseTtl();
        String traceId = MDC.get(TraceIdFilter.MDC_KEY);

        ChatActiveRunVO activeSummary = acquireAndPrePersistRun(
                chatSession, isNewSession, askMessage, ansMessage, runId, resolvedModel.getId(), now, userId, isRetry);

        LocalRunController controller = new LocalRunController(runId);
        controller.bindSyncThread(Thread.currentThread());
        localRuns.put(runId, controller);
        scheduleLeaseRenewal(controller, sessionId, runId, traceId, leaseTtl);

        try {
            List<Content> imageContents = Collections.emptyList();
            if (hasReadableImages(resolvedModel, attachments)) {
                publishStageStatus(runId, userId, sessionId, activeSummary,
                        STAGE_READING_ATTACHMENTS, "正在读取图片附件…", null);
                imageContents = buildImageContents(resolvedModel, attachments);
            }
            if (isRunCancelled(runId, controller)) {
                throw new BaseBusinessException("对话已停止生成");
            }

            snapshotMemoryToRedis(sessionId, runId, isNewSession);
            publishStageStatus(runId, userId, sessionId, activeSummary,
                    STAGE_WAITING_MODEL, "正在等待模型响应…", resolvedModel.getModel());

            Result<String> result = catAiService.chatResult(
                    sessionId, askContent, imageContents, invocationParameters);

            if (isRunCancelled(runId, controller)) {
                throw new BaseBusinessException("对话已停止生成");
            }

            ChatResponse finalResponse = result.finalResponse();
            AiMessage aiMessage = finalResponse == null ? null : finalResponse.aiMessage();
            TokenUsage usage = result.tokenUsage();
            LocalDateTime finishTime = LocalDateTime.now();

            ansMessage.setContent(result.content())
                    .setReasonContent(aiMessage == null ? null : aiMessage.thinking())
                    .setTokenCount(usage == null ? null : usage.totalTokenCount())
                    .setStatus(ChatMessageStatus.COMPLETED.name())
                    .setErrorMsg(null)
                    .setCreateTime(isRetry ? ansMessage.getCreateTime() : now)
                    .setUpdateTime(finishTime);

            if (!chatRunStore.tryClaimFinalize(runId, ChatMessageStatus.COMPLETED.name())) {
                throw new BaseBusinessException("对话状态已变更，请刷新查看");
            }

            persistCompletedTurnAndDispatchQa(chatSession, askMessage, ansMessage, finishTime);

            // 同步补齐 Stream 终态帧，保证非流式期间刷新页面挂载 chat/resume 的客户端也能无缝收到最终结果
            if (StringUtils.hasText(ansMessage.getReasonContent())) {
                chatRunStore.appendEvent(runId, ChatRunEvent.thinking(ansMessage.getReasonContent()));
            }
            if (StringUtils.hasText(ansMessage.getContent())) {
                chatRunStore.appendEvent(runId, ChatRunEvent.content(ansMessage.getContent()));
            }
            chatRunStore.appendEvent(runId, ChatRunEvent.done());
            chatRunStore.shortenStreamTtl(runId, STREAM_TERMINAL_TTL);
            chatRunStore.deleteMemorySnapshot(runId);

            return HttpResult.back(AiConvert.INSTANCE.toChatMessageVO(ansMessage));
        } catch (Throwable ex) {
            // 若由 stopChat 主动中断触发，清理线程中断位、补做空闲记忆回滚并直接返回停止提示
            Thread.interrupted();
            if (isRunCancelled(runId, controller)) {
                log.info("[AI-Run] 同步对话已主动停止 sessionId={}, runId={}", sessionId, runId);
                restoreMemoryIfSessionIdle(sessionId, runId);
                throw new BaseBusinessException("对话已停止生成");
            }
            String errMsg = resolveStreamErrorMessage(ex);
            log.error("[AI-Run] 同步对话生成失败 sessionId={}, runId={}", sessionId, runId, ex);
            finalizeRunFailed(chatSession, userId, ansMessage, runId, null, null, errMsg, controller);
            if (ex instanceof BaseBusinessException biz) {
                throw biz;
            }
            throw new BaseBusinessException(errMsg);
        } finally {
            Thread.interrupted();
            chatRunStore.releaseSessionRun(sessionId, userId, runId);
            cleanupLocalRun(runId, controller);
        }
    }

    private ChatActiveRunVO acquireAndPrePersistRun(ChatSessionDO chatSession,
                                                    boolean isNewSession,
                                                    ChatMessageDO askMessage,
                                                    ChatMessageDO ansMessage,
                                                    String runId,
                                                    String modelId,
                                                    LocalDateTime now,
                                                    String userId,
                                                    boolean isRetry) {
        String sessionId = chatSession.getSessionId();
        ChatActiveRunVO activeSummary = new ChatActiveRunVO()
                .setSessionId(sessionId)
                .setRunId(runId)
                .setMessageId(ansMessage.getMessageId())
                .setTitle(chatSession.getTitle())
                .setStage(STAGE_PREPARING)
                .setStatusText("正在准备对话上下文…")
                .setStartTime(now);

        boolean acquired = chatRunStore.tryAcquireSessionRun(
                sessionId, userId, activeSummary, nodeId, aiProperties.getMaxActiveRunsPerUser(), resolveLeaseTtl());
        if (!acquired) {
            throw new BaseBusinessException(CONCURRENT_SESSION_MSG);
        }

        try {
            prePersistTurnInTx(chatSession, isNewSession, askMessage, ansMessage, runId, modelId, now, isRetry);
        } catch (Throwable ex) {
            chatRunStore.releaseSessionRun(sessionId, userId, runId);
            throw ex;
        }
        return activeSummary;
    }

    private void scheduleLeaseRenewal(LocalRunController controller,
                                      String sessionId,
                                      String runId,
                                      String traceId,
                                      Duration leaseTtl) {
        if (sseHeartbeatScheduler == null) {
            return;
        }
        long renewIntervalMs = Math.max(3_000L, leaseTtl.toMillis() / 3L);
        controller.setLeaseFuture(sseHeartbeatScheduler.scheduleAtFixedRate(
                () -> runWithTraceId(traceId, () -> {
                    try {
                        if (!controller.isStopped() && !chatRunStore.isCancelled(runId)) {
                            chatRunStore.renewLease(runId, nodeId, leaseTtl);
                        }
                    } catch (Exception ex) {
                        log.warn("[AI-Run] 续期节点租约异常 sessionId={}, runId={}: {}",
                                sessionId, runId, ex.getMessage());
                    }
                }),
                renewIntervalMs, renewIntervalMs, TimeUnit.MILLISECONDS));
    }

    private void persistCompletedTurnAndDispatchQa(ChatSessionDO chatSession,
                                                   ChatMessageDO askMessage,
                                                   ChatMessageDO ansMessage,
                                                   LocalDateTime finishTime) {
        executeInTx(() -> {
            touchSessionUpdateTime(chatSession.getSessionId(), finishTime);
            chatMessageMapper.update(null, new LambdaUpdateWrapper<ChatMessageDO>()
                    .eq(ChatMessageDO::getMessageId, ansMessage.getMessageId())
                    .set(ChatMessageDO::getContent, ansMessage.getContent())
                    .set(ChatMessageDO::getReasonContent, ansMessage.getReasonContent())
                    .set(ChatMessageDO::getTokenCount, ansMessage.getTokenCount())
                    .set(ChatMessageDO::getModelId, ansMessage.getModelId())
                    .set(ChatMessageDO::getStatus, ChatMessageStatus.COMPLETED.name())
                    .set(ChatMessageDO::getErrorMsg, null)
                    .set(ChatMessageDO::getUpdateTime, finishTime));

            // 仅当 COMPLETED 且正文非空时投递 QA 向量消息，文档 ID 使用确定性 ansMessage.messageId 实现幂等覆盖
            if (StringUtils.hasText(ansMessage.getContent())) {
                QaVectorMessage qaMessage = buildQaVectorMessage(chatSession, askMessage, ansMessage, finishTime);
                TransactionUtils.afterCommit(() -> qaVectorProducer.send(qaMessage));
            }
        });
    }

    private void touchSessionUpdateTime(String sessionId, LocalDateTime updateTime) {
        chatSessionMapper.update(null, new LambdaUpdateWrapper<ChatSessionDO>()
                .eq(ChatSessionDO::getSessionId, sessionId)
                .set(ChatSessionDO::getUpdateTime, updateTime));
    }

    private void prePersistTurnInTx(ChatSessionDO chatSession,
                                    boolean isNewSession,
                                    ChatMessageDO askMessage,
                                    ChatMessageDO ansMessage,
                                    String runId,
                                    String modelId,
                                    LocalDateTime now,
                                    boolean isRetry) {
        executeInTx(() -> {
            if (isRetry) {
                touchSessionUpdateTime(chatSession.getSessionId(), now);
                chatMessageMapper.update(null, new LambdaUpdateWrapper<ChatMessageDO>()
                        .eq(ChatMessageDO::getMessageId, ansMessage.getMessageId())
                        .set(ChatMessageDO::getStatus, ChatMessageStatus.STREAMING.name())
                        .set(ChatMessageDO::getErrorMsg, null)
                        .set(ChatMessageDO::getContent, null)
                        .set(ChatMessageDO::getReasonContent, null)
                        .set(ChatMessageDO::getTokenCount, null)
                        .set(ChatMessageDO::getRunId, runId)
                        .set(ChatMessageDO::getModelId, modelId)
                        .set(ChatMessageDO::getUpdateTime, now));
            } else {
                if (isNewSession) {
                    chatSessionMapper.insert(chatSession);
                } else {
                    touchSessionUpdateTime(chatSession.getSessionId(), now);
                }
                chatMessageMapper.insert(askMessage);
                chatMessageMapper.insert(ansMessage);
            }
        });
    }

    private boolean deleteStoppedTurnInTx(String sessionId, ChatMessageDO streamingAns) {
        AtomicBoolean sessionDeleted = new AtomicBoolean(false);
        executeInTx(() -> {
            chatMessageMapper.delete(new LambdaQueryWrapper<ChatMessageDO>()
                    .eq(ChatMessageDO::getSessionId, sessionId)
                    .eq(ChatMessageDO::getMessageId, streamingAns.getMessageId()));
            if (StringUtils.hasText(streamingAns.getParentMessageId())) {
                chatMessageMapper.delete(new LambdaQueryWrapper<ChatMessageDO>()
                        .eq(ChatMessageDO::getSessionId, sessionId)
                        .eq(ChatMessageDO::getMessageId, streamingAns.getParentMessageId()));
            }
            Long remaining = chatMessageMapper.selectCount(new LambdaQueryWrapper<ChatMessageDO>()
                    .eq(ChatMessageDO::getSessionId, sessionId));
            if (remaining == null || remaining <= 0L) {
                chatSessionMapper.delete(new LambdaQueryWrapper<ChatSessionDO>()
                        .eq(ChatSessionDO::getSessionId, sessionId));
                sessionDeleted.set(true);
            }
        });
        return sessionDeleted.get();
    }

    private void snapshotMemoryToRedis(String sessionId, String runId, boolean isNewSession) {
        if (dbMemoryStore == null || chatRunStore == null) {
            return;
        }
        try {
            if (isNewSession) {
                chatRunStore.saveMemorySnapshot(runId, ChatRunStore.EMPTY_MEMORY_SENTINEL);
                return;
            }
            List<ChatMessage> existing = dbMemoryStore.getMessages(sessionId);
            if (CollectionUtils.isEmpty(existing)) {
                chatRunStore.saveMemorySnapshot(runId, ChatRunStore.EMPTY_MEMORY_SENTINEL);
            } else {
                chatRunStore.saveMemorySnapshot(runId, ChatMessageSerializer.messagesToJson(existing));
            }
        } catch (Exception ex) {
            log.warn("[AI-Run] 保存会话记忆快照失败 sessionId={}, runId={}: {}", sessionId, runId, ex.getMessage());
        }
    }

    private void restoreMemoryFromRunSnapshot(String sessionId, String runId, boolean deleteSnapshot) {
        if (dbMemoryStore == null || chatRunStore == null || !StringUtils.hasText(runId)) {
            return;
        }
        String snapshot = chatRunStore.getMemorySnapshot(runId);
        if (snapshot == null) {
            return;
        }
        try {
            if (ChatRunStore.EMPTY_MEMORY_SENTINEL.equals(snapshot)) {
                dbMemoryStore.deleteMessages(sessionId);
            } else {
                List<ChatMessage> restored = ChatMessageDeserializer.messagesFromJson(snapshot);
                if (CollectionUtils.isEmpty(restored)) {
                    dbMemoryStore.deleteMessages(sessionId);
                } else {
                    dbMemoryStore.updateMessages(sessionId, restored);
                }
            }
        } catch (Exception ex) {
            log.warn("[AI-Run] 依据快照回滚会话记忆失败 sessionId={}, runId={}: {}", sessionId, runId, ex.getMessage());
        } finally {
            if (deleteSnapshot) {
                chatRunStore.deleteMemorySnapshot(runId);
            }
        }
    }

    private void restoreMemoryIfSessionIdle(String sessionId, String runId) {
        if (chatRunStore == null || chatRunStore.getActiveRunId(sessionId) != null) {
            return;
        }
        restoreMemoryFromRunSnapshot(sessionId, runId, true);
    }

    private void deleteSessionMemoryQuietly(String sessionId) {
        if (dbMemoryStore == null) {
            return;
        }
        try {
            dbMemoryStore.deleteMessages(sessionId);
        } catch (Exception ex) {
            log.warn("[AI-Run] 清理空会话记忆失败 sessionId={}: {}", sessionId, ex.getMessage());
        }
    }

    // ==================== 辅助方法 ====================

    private void publishStageStatus(String runId,
                                    String userId,
                                    String sessionId,
                                    ChatActiveRunVO activeSummary,
                                    String stage,
                                    String message,
                                    String detail) {
        ChatStatusVO statusVO = new ChatStatusVO()
                .setStage(stage)
                .setMessage(message)
                .setDetail(detail);
        chatRunStore.appendEvent(runId, ChatRunEvent.status(writeJsonQuietly(statusVO)));
        activeSummary.setStage(stage).setStatusText(message);
        chatRunStore.updateUserRunSummary(userId, sessionId, activeSummary);
    }

    private void emitToolStartStatus(String runId,
                                     String userId,
                                     String sessionId,
                                     ChatActiveRunVO activeSummary,
                                     ToolExecutionRequest request,
                                     List<FileInfoVO> attachments) {
        String toolName = request == null ? null : request.name();
        if (TOOL_PARSE_TO_MARKDOWN.equals(toolName)) {
            String filename = resolveParsingFilename(request.arguments(), attachments);
            String message = StringUtils.hasText(filename)
                    ? "正在解析文档 " + filename + "…"
                    : "正在解析文档…";
            publishStageStatus(runId, userId, sessionId, activeSummary, STAGE_PARSING_FILE, message, filename);
            return;
        }
        String message = StringUtils.hasText(toolName)
                ? "正在执行工具 " + toolName + "…"
                : "正在执行工具…";
        publishStageStatus(runId, userId, sessionId, activeSummary, STAGE_CALLING_TOOL, message, toolName);
    }

    private void hydrateGeneratingFlag(String userId, List<ChatSessionVO> records) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<String> activeSessionIds = chatRunStore == null
                ? Collections.emptySet()
                : chatRunStore.listActiveSessionIds(userId);
        for (ChatSessionVO vo : records) {
            vo.setGenerating(activeSessionIds.contains(vo.getSessionId()));
        }
    }

    private ChatMessageDO locateAssistantMessageForResume(String sessionId, String runId) {
        if (StringUtils.hasText(runId)) {
            return chatMessageMapper.selectOne(new LambdaQueryWrapper<ChatMessageDO>()
                    .eq(ChatMessageDO::getSessionId, sessionId)
                    .eq(ChatMessageDO::getRunId, runId)
                    .eq(ChatMessageDO::getRole, ChatRole.ASSISTANT.name())
                    .orderByDesc(ChatMessageDO::getId)
                    .last("LIMIT 1"));
        }
        return chatMessageMapper.selectOne(new LambdaQueryWrapper<ChatMessageDO>()
                .eq(ChatMessageDO::getSessionId, sessionId)
                .eq(ChatMessageDO::getRole, ChatRole.ASSISTANT.name())
                .orderByDesc(ChatMessageDO::getId)
                .last("LIMIT 1"));
    }

    private ChatMessageDO locateStreamingAssistantMessage(String sessionId, String runId) {
        LambdaQueryWrapper<ChatMessageDO> wrapper = new LambdaQueryWrapper<ChatMessageDO>()
                .eq(ChatMessageDO::getSessionId, sessionId)
                .eq(ChatMessageDO::getRole, ChatRole.ASSISTANT.name())
                .eq(ChatMessageDO::getStatus, ChatMessageStatus.STREAMING.name());
        if (StringUtils.hasText(runId)) {
            wrapper.eq(ChatMessageDO::getRunId, runId);
        }
        wrapper.orderByDesc(ChatMessageDO::getId).last("LIMIT 1");
        return chatMessageMapper.selectOne(wrapper);
    }

    private SseEmitter emitTailEntriesAndComplete(String sessionId,
                                                  String messageId,
                                                  String runId,
                                                  List<ChatRunStreamEntry> firstBatch) {
        SseEmitter emitter = createSseEmitter(Math.max(10_000L, aiProperties.getSseTimeoutMs()));
        AtomicBoolean detached = new AtomicBoolean(false);
        boolean sentTerminal = false;
        List<ChatRunStreamEntry> batch = firstBatch;
        String cursor = null;

        while (!batch.isEmpty() && !sentTerminal && !detached.get()) {
            for (ChatRunStreamEntry entry : batch) {
                cursor = entry.entryId();
                sentTerminal = emitStreamEntry(emitter, sessionId, messageId, entry, detached);
                if (sentTerminal || detached.get()) {
                    break;
                }
            }
            if (!sentTerminal && !detached.get()) {
                batch = chatRunStore.readEvents(runId, cursor, STREAM_READ_BATCH_SIZE, Duration.ZERO);
            }
        }

        if (!sentTerminal && !detached.get()) {
            try {
                emitter.send(SseEmitter.event().data(HttpResult.back("[DONE]"), MediaType.APPLICATION_JSON));
                emitter.complete();
            } catch (IOException | IllegalStateException ignored) {
                // 客户端已断
            }
        }
        return emitter;
    }

    private SseEmitter emitSingleEventAndComplete(String eventName, Object payload) {
        SseEmitter emitter = createSseEmitter(Math.max(10_000L, aiProperties.getSseTimeoutMs()));
        try {
            emitter.send(SseEmitter.event().name(eventName).data(payload, MediaType.APPLICATION_JSON));
            emitter.complete();
        } catch (IOException | IllegalStateException ignored) {
            // 客户端已断
        }
        return emitter;
    }

    private SseEmitter emitSingleErrorAndComplete(String message) {
        SseEmitter emitter = createSseEmitter(Math.max(10_000L, aiProperties.getSseTimeoutMs()));
        sendSseErrorAndCompleteQuietly(emitter, message, new AtomicBoolean(false));
        return emitter;
    }

    private void sendSseErrorAndCompleteQuietly(SseEmitter emitter, String message, AtomicBoolean detached) {
        if (!detached.compareAndSet(false, true)) {
            return;
        }
        try {
            emitter.send(SseEmitter.event().data(
                    HttpResult.back(HttpResultStatus.ERROR.code(), null, message), MediaType.APPLICATION_JSON));
            emitter.complete();
        } catch (IOException | IllegalStateException ignored) {
            // 客户端已断
        }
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

    private QaVectorMessage buildQaVectorMessage(ChatSessionDO chatSession,
                                                 ChatMessageDO askMessage,
                                                 ChatMessageDO ansMessage,
                                                 LocalDateTime finishTime) {
        // 使用确定性 ID = ansMessage.messageId，确保 OpenSearch 按 _id 幂等覆盖并支持未来精准更新/删除
        return new QaVectorMessage()
                .setId(ansMessage.getMessageId())
                .setSessionId(chatSession.getSessionId())
                .setQuestionMessageId(askMessage.getMessageId())
                .setQuestion(askMessage.getContent())
                .setAnswerMessageId(ansMessage.getMessageId())
                .setAnswer(ansMessage.getContent())
                .setCreateBy(chatSession.getUserId())
                .setCreateTime(finishTime);
    }

    private void fillAssistantMessage(ChatMessageDO ansMessage,
                                      ChatResponse response,
                                      String fallbackContent,
                                      String fallbackThinking) {
        AiMessage aiMessage = response == null ? null : response.aiMessage();
        TokenUsage usage = response == null ? null : response.tokenUsage();
        String finalText = aiMessage != null && aiMessage.text() != null ? aiMessage.text() : fallbackContent;
        String finalThinking = aiMessage != null && aiMessage.thinking() != null ? aiMessage.thinking() : fallbackThinking;
        ansMessage.setContent(finalText)
                .setReasonContent(finalThinking)
                .setTokenCount(usage == null ? null : usage.totalTokenCount())
                .setUpdateTime(LocalDateTime.now());
    }

    private void executeInTx(Runnable action) {
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> action.run());
        } else {
            action.run();
        }
    }

    private AiResolvedModel resolveModel(String modelId) {
        return StringUtils.hasText(modelId)
                ? aiModelService.resolveModelById(modelId.trim())
                : aiModelService.resolveDefaultModel(ModelType.CHAT);
    }

    private ChatSessionDO requireOwnedSession(String rawSessionId, String userId) {
        String sessionId = rawSessionId.trim();
        ChatSessionDO session = chatSessionMapper.selectOne(new LambdaQueryWrapper<ChatSessionDO>()
                .eq(ChatSessionDO::getSessionId, sessionId)
                .eq(ChatSessionDO::getUserId, userId));
        if (session == null) {
            throw new BaseBusinessException("会话 ID 无效或无权访问");
        }
        return session;
    }

    private String requireOwnedSessionId(String rawSessionId) {
        String userId = String.valueOf(SecurityUtils.getUserId());
        return requireOwnedSession(rawSessionId, userId).getSessionId();
    }

    private InvocationParameters buildInvocationParameters(LoginUser loginUser) {
        Map<String, Object> params = new HashMap<>(2);
        params.put(AiConstants.INVOCATION_PARAM_LOGIN_USER, loginUser);
        String traceId = MDC.get(TraceIdFilter.MDC_KEY);
        if (StringUtils.hasText(traceId)) {
            params.put(AiConstants.INVOCATION_PARAM_TRACE_ID, traceId);
        }
        return InvocationParameters.from(params);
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
            return requireOwnedSession(dto.getSessionId(), userId);
        }
        return new ChatSessionDO()
                .setSessionId(newUuid())
                .setUserId(userId)
                .setTitle(buildDefaultTitle(dto.getContent()))
                .setCreateTime(now)
                .setUpdateTime(now);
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

    private void cancelLocalRun(String runId) {
        if (!StringUtils.hasText(runId)) {
            return;
        }
        LocalRunController controller = localRuns.get(runId);
        if (controller != null) {
            controller.cancelLocally();
        }
    }

    private void cleanupLocalRun(String runId, LocalRunController controller) {
        controller.stopTimers();
        localRuns.remove(runId, controller);
    }

    private boolean isRunCancelled(String runId, LocalRunController controller) {
        return controller.isCancelled() || chatRunStore.isCancelled(runId);
    }

    private Duration resolveLeaseTtl() {
        return Duration.ofMillis(Math.max(10_000L, aiProperties.getRunLeaseMs()));
    }

    private ChatStopVO toStopVO(ChatStoppedVO stoppedVO, boolean stopped) {
        return new ChatStopVO()
                .setStopped(stopped)
                .setSessionDeleted(stoppedVO.isSessionDeleted())
                .setSessionId(stoppedVO.getSessionId())
                .setMessageId(stoppedVO.getMessageId())
                .setParentMessageId(stoppedVO.getParentMessageId())
                .setRunId(stoppedVO.getRunId());
    }

    private String truncateErrorMsg(String message) {
        if (!StringUtils.hasText(message)) {
            return "AI 服务响应异常，请稍后重试";
        }
        String trimmed = message.trim();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) : trimmed;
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
            if (current instanceof HttpTimeoutException
                    || current instanceof SocketTimeoutException
                    || current instanceof TimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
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

    private String writeJsonQuietly(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("序列化 SSE 事件载荷失败", ex);
        }
    }

    private <T> T readJsonQuietly(String raw, Class<T> type) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, type);
        } catch (Exception ex) {
            log.warn("[AI-SSE] 反序列化事件载荷失败 type={}: {}", type.getSimpleName(), ex.getMessage());
            return null;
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

    // ==================== 内部辅助类：本地任务控制与增量微批缓冲 ====================

    private static final class LocalRunController {

        private final String runId;
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private final AtomicBoolean stopped = new AtomicBoolean(false);
        private final AtomicReference<StreamingHandle> handleRef = new AtomicReference<>();
        private final AtomicReference<Thread> syncThreadRef = new AtomicReference<>();
        private final AtomicReference<ScheduledFuture<?>> leaseFutureRef = new AtomicReference<>();
        private final AtomicReference<ScheduledFuture<?>> coalesceFutureRef = new AtomicReference<>();
        private final AtomicReference<ScheduledFuture<?>> dbSnapshotFutureRef = new AtomicReference<>();
        private final AtomicReference<ScheduledFuture<?>> timeoutFutureRef = new AtomicReference<>();

        private LocalRunController(String runId) {
            this.runId = runId;
        }

        void setLeaseFuture(ScheduledFuture<?> future) {
            leaseFutureRef.set(future);
            if (stopped.get()) {
                cancelFuture(leaseFutureRef);
            }
        }

        void setCoalesceFuture(ScheduledFuture<?> future) {
            coalesceFutureRef.set(future);
            if (stopped.get()) {
                cancelFuture(coalesceFutureRef);
            }
        }

        void setDbSnapshotFuture(ScheduledFuture<?> future) {
            dbSnapshotFutureRef.set(future);
            if (stopped.get()) {
                cancelFuture(dbSnapshotFutureRef);
            }
        }

        void setTimeoutFuture(ScheduledFuture<?> future) {
            timeoutFutureRef.set(future);
            if (stopped.get()) {
                cancelFuture(timeoutFutureRef);
            }
        }

        boolean registerAndCheckActive(StreamingHandle handle) {
            if (handle != null) {
                handleRef.set(handle);
                if (cancelled.get() || stopped.get()) {
                    cancelHandleQuietly(handle);
                    return false;
                }
            }
            return !cancelled.get() && !stopped.get();
        }

        boolean isCancelled() {
            return cancelled.get();
        }

        boolean isStopped() {
            return stopped.get();
        }

        void bindSyncThread(Thread thread) {
            syncThreadRef.set(thread);
        }

        void cancelLocally() {
            if (!cancelled.compareAndSet(false, true)) {
                return;
            }
            stopTimers();
            StreamingHandle handle = handleRef.get();
            if (handle != null) {
                cancelHandleQuietly(handle);
            }
            Thread syncThread = syncThreadRef.getAndSet(null);
            if (syncThread != null && syncThread != Thread.currentThread()) {
                syncThread.interrupt();
            }
        }

        void stopTimers() {
            stopped.set(true);
            syncThreadRef.set(null);
            cancelFuture(leaseFutureRef);
            cancelFuture(coalesceFutureRef);
            cancelFuture(dbSnapshotFutureRef);
            cancelFuture(timeoutFutureRef);
        }

        private void cancelFuture(AtomicReference<ScheduledFuture<?>> ref) {
            ScheduledFuture<?> future = ref.getAndSet(null);
            if (future != null) {
                future.cancel(false);
            }
        }

        private void cancelHandleQuietly(StreamingHandle handle) {
            try {
                if (!handle.isCancelled()) {
                    handle.cancel();
                }
            } catch (Exception ex) {
                log.debug("[AI-Run] 取消上游流句柄异常 runId={}: {}", runId, ex.getMessage());
            }
        }
    }

    /**
     * 增量微批缓冲器：将高频极短 token 合并写入 Redis Stream，并定期刷盘 MySQL 快照。
     */
    private final class DeltaBuffer {

        private final String runId;
        private final String messageId;
        private final String sessionId;
        private final Object lock = new Object();
        private final StringBuilder pendingThinking = new StringBuilder();
        private final StringBuilder pendingContent = new StringBuilder();
        private final StringBuilder fullThinking = new StringBuilder();
        private final StringBuilder fullContent = new StringBuilder();
        private boolean dbDirty = false;

        private DeltaBuffer(String runId, String messageId, String sessionId) {
            this.runId = runId;
            this.messageId = messageId;
            this.sessionId = sessionId;
        }

        void appendThinking(String delta, boolean immediateFlush) {
            if (!StringUtils.hasLength(delta)) {
                return;
            }
            String toFlushContent = null;
            String toFlushThinking = null;
            synchronized (lock) {
                if (!pendingContent.isEmpty()) {
                    toFlushContent = pendingContent.toString();
                    pendingContent.setLength(0);
                }
                pendingThinking.append(delta);
                fullThinking.append(delta);
                dbDirty = true;
                if (immediateFlush) {
                    toFlushThinking = pendingThinking.toString();
                    pendingThinking.setLength(0);
                }
            }
            if (toFlushContent != null) {
                chatRunStore.appendEvent(runId, ChatRunEvent.content(toFlushContent));
            }
            if (toFlushThinking != null) {
                chatRunStore.appendEvent(runId, ChatRunEvent.thinking(toFlushThinking));
            }
        }

        void appendContent(String delta, boolean immediateFlush) {
            if (!StringUtils.hasLength(delta)) {
                return;
            }
            String toFlushThinking = null;
            String toFlushContent = null;
            synchronized (lock) {
                if (!pendingThinking.isEmpty()) {
                    toFlushThinking = pendingThinking.toString();
                    pendingThinking.setLength(0);
                }
                pendingContent.append(delta);
                fullContent.append(delta);
                dbDirty = true;
                if (immediateFlush) {
                    toFlushContent = pendingContent.toString();
                    pendingContent.setLength(0);
                }
            }
            if (toFlushThinking != null) {
                chatRunStore.appendEvent(runId, ChatRunEvent.thinking(toFlushThinking));
            }
            if (toFlushContent != null) {
                chatRunStore.appendEvent(runId, ChatRunEvent.content(toFlushContent));
            }
        }

        void flushPendingToStream() {
            String thinkingChunk = null;
            String contentChunk = null;
            synchronized (lock) {
                if (!pendingThinking.isEmpty()) {
                    thinkingChunk = pendingThinking.toString();
                    pendingThinking.setLength(0);
                }
                if (!pendingContent.isEmpty()) {
                    contentChunk = pendingContent.toString();
                    pendingContent.setLength(0);
                }
            }
            if (thinkingChunk != null) {
                chatRunStore.appendEvent(runId, ChatRunEvent.thinking(thinkingChunk));
            }
            if (contentChunk != null) {
                chatRunStore.appendEvent(runId, ChatRunEvent.content(contentChunk));
            }
        }

        void flushSnapshotToDbIfDirty() {
            String contentSnapshot;
            String thinkingSnapshot;
            synchronized (lock) {
                if (!dbDirty) {
                    return;
                }
                dbDirty = false;
                contentSnapshot = fullContent.isEmpty() ? null : fullContent.toString();
                thinkingSnapshot = fullThinking.isEmpty() ? null : fullThinking.toString();
            }
            try {
                executeInTx(() -> chatMessageMapper.update(null, new LambdaUpdateWrapper<ChatMessageDO>()
                        .eq(ChatMessageDO::getMessageId, messageId)
                        .eq(ChatMessageDO::getStatus, ChatMessageStatus.STREAMING.name())
                        .set(contentSnapshot != null, ChatMessageDO::getContent, contentSnapshot)
                        .set(thinkingSnapshot != null, ChatMessageDO::getReasonContent, thinkingSnapshot)
                        .set(ChatMessageDO::getUpdateTime, LocalDateTime.now())));
            } catch (Exception ex) {
                log.debug("[AI-Run] 周期刷新消息快照忽略异常 sessionId={}, messageId={}: {}",
                        sessionId, messageId, ex.getMessage());
            }
        }

        String snapshotContent() {
            synchronized (lock) {
                return fullContent.isEmpty() ? null : fullContent.toString();
            }
        }

        String snapshotThinking() {
            synchronized (lock) {
                return fullThinking.isEmpty() ? null : fullThinking.toString();
            }
        }
    }

}
