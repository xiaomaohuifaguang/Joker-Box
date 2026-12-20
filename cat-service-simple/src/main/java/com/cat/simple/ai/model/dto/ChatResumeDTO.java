package com.cat.simple.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 流式对话断线/刷新续接请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "AI 流式对话断线/刷新续接请求参数")
public class ChatResumeDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "会话 ID 不能为空")
    @Schema(description = "会话唯一标识（UUID）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String sessionId;

    @Schema(description = "目标生成任务 ID（可选，不传时按会话当前最新任务自动定位）")
    private String runId;

    @Schema(description = "上次已消费的 SSE 事件 ID（Redis Stream Entry ID，不传时从头回放）")
    private String lastEventId;

}
