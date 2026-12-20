package com.cat.simple.ai.model.dto;

import com.cat.common.model.page.CursorQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serial;

/**
 * AI 对话历史消息游标分页查询参数
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Accessors(chain = true)
@Schema(description = "AI 对话历史消息游标分页查询参数")
public class ChatMessageCursorQueryDTO extends CursorQuery {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "会话唯一标识（UUID）", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "会话 ID 不能为空")
    private String sessionId;

}
