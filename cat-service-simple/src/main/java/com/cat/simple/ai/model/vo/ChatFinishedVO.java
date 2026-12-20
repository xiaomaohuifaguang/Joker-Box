package com.cat.simple.ai.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * SSE 续接竞态已完工单帧载荷（经 {@code event: finished} 以精简 JSON 下发，前端用于全量覆盖占位气泡）
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "SSE 续接竞态已完工单帧载荷")
public class ChatFinishedVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "会话唯一标识（UUID）")
    private String sessionId;

    @Schema(description = "助手消息唯一标识（UUID）")
    private String messageId;

    @Schema(description = "关联提问消息唯一标识（UUID）")
    private String parentMessageId;

    @Schema(description = "生成任务唯一标识（UUID）")
    private String runId;

    @Schema(description = "使用的模型 ID")
    private String modelId;

    @Schema(description = "完整正文内容")
    private String content;

    @Schema(description = "完整思考过程内容")
    private String reasonContent;

    @Schema(description = "Token 消耗总数")
    private Integer tokenCount;

    @Schema(description = "消息最终状态（COMPLETED）")
    private String status;

    @Schema(description = "消息创建时间")
    private LocalDateTime createTime;

    @Schema(description = "消息更新时间")
    private LocalDateTime updateTime;

}
