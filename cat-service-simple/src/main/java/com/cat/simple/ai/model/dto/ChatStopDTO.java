package com.cat.simple.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 流式对话主动停止请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "AI 流式对话主动停止请求参数")
public class ChatStopDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "会话 ID 不能为空")
    @Schema(description = "会话唯一标识（UUID）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String sessionId;

    @Schema(description = "目标生成任务 ID（可选，不传时停止当前会话进行中的任务）")
    private String runId;

}
