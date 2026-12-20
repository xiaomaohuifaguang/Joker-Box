package com.cat.simple.ai.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * SSE 流式对话建连首帧元信息（经 {@code event: meta} 以精简 JSON 下发）
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "SSE 流式对话首帧元信息")
public class ChatMetaVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "会话唯一标识（UUID）")
    private String sessionId;

    @Schema(description = "助手消息唯一标识（UUID）")
    private String messageId;

    @JsonProperty("isNewSession")
    @Schema(description = "是否为本轮新建且尚未落库的会话（true 时前端仅在收到 [DONE] 后锁定）")
    private boolean newSession;

}
