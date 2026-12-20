package com.cat.simple.ai.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 当前用户正在后台生成中的 AI 会话摘要对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "AI 活跃生成任务摘要对象")
public class ChatActiveRunVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "会话唯一标识（UUID）")
    private String sessionId;

    @Schema(description = "本轮生成任务 ID")
    private String runId;

    @Schema(description = "助手占位消息 ID")
    private String messageId;

    @Schema(description = "会话标题")
    private String title;

    @Schema(description = "当前执行阶段")
    private String stage;

    @Schema(description = "当前阶段中文提示文案")
    private String statusText;

    @Schema(description = "任务启动时间")
    private LocalDateTime startTime;

}
