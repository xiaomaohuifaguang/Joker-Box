package com.cat.simple.ai.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 流式对话主动停止响应对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "AI 流式对话主动停止响应对象")
public class ChatStopVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "是否成功执行了停止操作")
    private boolean stopped;

    @Schema(description = "新会话因删除本轮预插记录后变空而同步删除时为 true")
    private boolean sessionDeleted;

    @Schema(description = "会话唯一标识（UUID）")
    private String sessionId;

    @Schema(description = "已停止并清理的助手消息 ID")
    private String messageId;

    @Schema(description = "一并清理的关联用户提问消息 ID")
    private String parentMessageId;

    @Schema(description = "已停止的生成任务 ID")
    private String runId;

}
