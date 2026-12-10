package com.cat.simple.ai.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * SSE 流式对话分片响应对象（每次推送独立实例，避免并发覆盖）
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "SSE 流式对话分片响应对象")
public class ChatChunkVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "会话唯一标识（UUID）")
    private String sessionId;

    @Schema(description = "助手消息唯一标识（UUID）")
    private String messageId;

    @Schema(description = "正文增量文本")
    private String content;

    @Schema(description = "思考过程增量文本")
    private String reasonContent;

}
