package com.cat.simple.ai.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * SSE 主动停止事件载荷（经 {@code event: stopped} 以精简 JSON 下发）
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "SSE 主动停止事件载荷")
public class ChatStoppedVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "会话唯一标识（UUID）")
    private String sessionId;

    @Schema(description = "已停止并清理的助手消息 ID")
    private String messageId;

    @Schema(description = "一并清理的关联用户提问消息 ID")
    private String parentMessageId;

    @Schema(description = "已停止的生成任务 ID")
    private String runId;

    @Schema(description = "空新会话是否已同步删除")
    private boolean sessionDeleted;

}
