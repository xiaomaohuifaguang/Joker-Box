package com.cat.simple.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * AI 对话请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "AI 对话请求参数")
public class ChatRequestDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "模型 ID（不传时回退至默认 CHAT 模型）")
    private String modelId;

    @Schema(description = "会话 UUID（不传时创建新会话）")
    private String sessionId;

    @NotBlank(message = "对话内容不能为空")
    @Schema(description = "用户输入内容", requiredMode = Schema.RequiredMode.REQUIRED)
    private String content;

    @Schema(description = "本次对话附带的 Agent 文件 ID 列表")
    private List<String> fileIds;

    @Schema(description = "是否使用 SSE 流式响应（默认 false）")
    private boolean stream = false;

}
