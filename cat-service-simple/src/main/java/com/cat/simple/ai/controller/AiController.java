package com.cat.simple.ai.controller;

import com.cat.common.model.response.HttpResult;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.model.dto.ChatRequestDTO;
import com.cat.simple.ai.model.vo.AiChannelVO;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.ChatMessageVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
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
    public Object chat(@Valid @RequestBody ChatRequestDTO dto) {
        return aiChatService.chat(dto);
    }

    @Operation(summary = "当前用户会话列表")
    @GetMapping("/sessions")
    public HttpResult<List<ChatSessionVO>> sessions() {
        return HttpResult.back(aiChatService.sessions());
    }

    @Operation(summary = "会话消息列表")
    @GetMapping("/messages")
    public HttpResult<List<ChatMessageVO>> messages(
            @Parameter(description = "会话 UUID", required = true)
            @NotBlank(message = "会话 ID 不能为空")
            @RequestParam("sessionId") String sessionId) {
        return HttpResult.back(aiChatService.messages(sessionId));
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
