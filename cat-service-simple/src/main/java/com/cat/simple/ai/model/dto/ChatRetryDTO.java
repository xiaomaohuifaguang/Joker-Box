package com.cat.simple.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 对话失败消息原地重试请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "AI 对话失败消息原地重试请求参数")
public class ChatRetryDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "会话 ID 不能为空")
    @Schema(description = "会话唯一标识（UUID）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String sessionId;

    @NotBlank(message = "待重试消息 ID 不能为空")
    @Schema(description = "当前会话末尾失败的助手消息 ID（messageId）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String messageId;

    @Schema(description = "本次重试选用的模型 ID（可选，不传时回退原消息模型或默认 CHAT 模型）")
    private String modelId;

    @Schema(description = "是否使用 SSE 流式响应（默认 true）")
    private boolean stream = true;

}
