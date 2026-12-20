package com.cat.simple.ai.controller;

import com.cat.common.model.page.CursorQuery;
import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.model.dto.ChatMessageCursorQueryDTO;
import com.cat.simple.ai.model.dto.ChatMessageQueryDTO;
import com.cat.simple.ai.model.dto.ChatRequestDTO;
import com.cat.simple.ai.model.dto.ChatResumeDTO;
import com.cat.simple.ai.model.dto.ChatRetryDTO;
import com.cat.simple.ai.model.dto.ChatStopDTO;
import com.cat.simple.ai.model.vo.AiChannelVO;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.ChatActiveRunVO;
import com.cat.simple.ai.model.vo.ChatMessageVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
import com.cat.simple.ai.model.vo.ChatStopVO;
import com.cat.simple.ai.service.AiChannelService;
import com.cat.simple.ai.service.AiChatService;
import com.cat.simple.file.model.vo.FileInfoVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * AI 对话、会话历史与多模态附件接口
 */
@Tag(name = "AI 对话接口")
@Validated
@RestController
@RequestMapping("/ai/completions")
@RequiredArgsConstructor
public class AiController {

    private final AiChatService aiChatService;
    private final AiChannelService aiChannelService;

    @Operation(summary = "发起对话（支持同步响应与 SSE 流式推送）")
    @PostMapping("/chat")
    public Object chat(@Valid @RequestBody ChatRequestDTO dto, HttpServletResponse response) {
        Object result = aiChatService.chat(dto);
        applySseHeadersIfNeeded(result, response);
        return result;
    }

    @Operation(summary = "断线/刷新续接流式对话（静态路由，任意集群节点可接续）")
    @PostMapping("/chat/resume")
    public SseEmitter resumeChat(@Valid @RequestBody ChatResumeDTO dto, HttpServletResponse response) {
        SseEmitter emitter = aiChatService.resumeChat(dto);
        applySseHeadersIfNeeded(emitter, response);
        return emitter;
    }

    @Operation(summary = "主动停止流式生成（跨节点取消上游、删除本轮预插记录并回滚记忆）")
    @PostMapping("/chat/stop")
    public HttpResult<ChatStopVO> stopChat(@Valid @RequestBody ChatStopDTO dto) {
        return HttpResult.back(aiChatService.stopChat(dto));
    }

    @Operation(summary = "原地重试当前会话末尾失败的助手消息（复用原提问，支持切换模型）")
    @PostMapping("/chat/retry")
    public Object retryChat(@Valid @RequestBody ChatRetryDTO dto, HttpServletResponse response) {
        Object result = aiChatService.retryChat(dto);
        applySseHeadersIfNeeded(result, response);
        return result;
    }

    @Operation(summary = "查询当前用户后台正在生成的活跃会话任务列表")
    @GetMapping("/chat/activeRuns")
    public HttpResult<List<ChatActiveRunVO>> activeRuns() {
        return HttpResult.back(aiChatService.activeRuns());
    }

    private void applySseHeadersIfNeeded(Object result, HttpServletResponse response) {
        if (result instanceof SseEmitter) {
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache, no-transform");
            response.setHeader("X-Accel-Buffering", "no");
        }
    }

    @Operation(summary = "分页查询当前用户会话列表")
    @PostMapping("/sessions")
    public HttpResult<PageResult<ChatSessionVO>> sessions(@RequestBody(required = false) PageQuery query) {
        return HttpResult.back(aiChatService.sessions(query));
    }

    @Operation(summary = "游标分页查询当前用户会话列表")
    @PostMapping("/sessions/cursorPage")
    public HttpResult<CursorResult<ChatSessionVO>> sessionsCursorPage(@RequestBody(required = false) CursorQuery query) {
        return HttpResult.back(aiChatService.sessionsCursorPage(query));
    }

    @Operation(summary = "分页查询会话历史消息（页间倒序取最新第 N 页、页内正序返回）")
    @PostMapping("/messages")
    public HttpResult<PageResult<ChatMessageVO>> messages(@Valid @RequestBody ChatMessageQueryDTO query) {
        return HttpResult.back(aiChatService.messages(query));
    }

    @Operation(summary = "游标分页查询会话历史消息（按最新倒序截断后正序返回）")
    @PostMapping("/messages/cursorPage")
    public HttpResult<CursorResult<ChatMessageVO>> messagesCursorPage(@Valid @RequestBody ChatMessageCursorQueryDTO query) {
        return HttpResult.back(aiChatService.messagesCursorPage(query));
    }

    @Operation(summary = "可用对话模型列表")
    @GetMapping("/models")
    public HttpResult<List<AiModelVO>> chatModels() {
        return HttpResult.back(aiChatService.chatModels());
    }

    @Operation(summary = "按渠道分组的可用对话模型列表")
    @GetMapping("/channelsWithModels")
    public HttpResult<List<AiChannelVO>> channelsWithModels() {
        return HttpResult.back(aiChannelService.listByType(ModelType.CHAT));
    }

    @Operation(summary = "上传对话附件（图片或文档）")
    @PostMapping(value = "/fileUpload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public HttpResult<FileInfoVO> fileUpload(
            @Parameter(description = "附件文件", required = true, schema = @Schema(format = "binary"))
            @RequestPart("uploadFile") MultipartFile uploadFile) {
        return HttpResult.back(aiChatService.fileUpload(uploadFile));
    }

    @Operation(summary = "下载对话附件")
    @GetMapping("/fileDownload")
    public void fileDownload(
            @Parameter(description = "文件唯一 ID", required = true)
            @NotBlank(message = "文件 ID 不能为空")
            @RequestParam("fileId") String fileId,
            HttpServletRequest request,
            HttpServletResponse response) {
        aiChatService.fileDownload(fileId, request, response);
    }

}
