package com.cat.simple.ai.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * SSE 流式对话阶段状态通知（经 {@code event: status} 以精简 JSON 下发）
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "SSE 流式对话阶段状态通知")
public class ChatStatusVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "阶段标识（PREPARING / READING_ATTACHMENTS / PARSING_FILE / CALLING_TOOL / WAITING_MODEL）")
    private String stage;

    @Schema(description = "面向前端直接展示的简短中文状态文案")
    private String message;

    @Schema(description = "可选补充信息（如文档名、工具名或模型标识）")
    private String detail;

}
