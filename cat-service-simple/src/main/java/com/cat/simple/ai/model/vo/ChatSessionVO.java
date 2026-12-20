package com.cat.simple.ai.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 对话会话视图对象
 */
@Data
@Accessors(chain = true)
@Schema(description = "AI 对话会话视图对象")
public class ChatSessionVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "主键 ID")
    private Integer id;

    @Schema(description = "会话唯一标识（UUID）")
    private String sessionId;

    @Schema(description = "所属用户 ID")
    private String userId;

    @Schema(description = "会话标题")
    private String title;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "最后更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "该会话当前是否正在后台生成回复（由 Redis 活跃态水合，非持久化字段）")
    private Boolean generating;

}
