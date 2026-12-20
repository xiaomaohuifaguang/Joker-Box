package com.cat.simple.ai.model.vo;

import com.cat.simple.file.model.vo.FileInfoVO;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 对话消息视图对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "AI 对话消息视图对象")
public class ChatMessageVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "主键 ID")
    private Integer id;

    @Schema(description = "消息唯一标识（UUID）")
    private String messageId;

    @Schema(description = "会话唯一标识（UUID）")
    private String sessionId;

    @Schema(description = "角色（SYSTEM / USER / ASSISTANT / TOOL）")
    private String role;

    @Schema(description = "消息正文内容")
    private String content;

    @Schema(description = "消息附带文件列表")
    private List<FileInfoVO> files;

    @Schema(description = "深度思考/推理过程内容")
    private String reasonContent;

    @Schema(description = "该条消息消耗的 Token 总数")
    private Integer tokenCount;

    @Schema(description = "消息状态（STREAMING / COMPLETED / FAILED）")
    private String status;

    @Schema(description = "失败提示文案（仅 status=FAILED 时返回）")
    private String errorMsg;

    @Schema(description = "关联提问消息 ID（仅 ASSISTANT 消息返回）")
    private String parentMessageId;

    @Schema(description = "流式生成任务 ID（仅 ASSISTANT 消息返回）")
    private String runId;

    @Schema(description = "使用的模型 ID（仅 ASSISTANT 消息返回）")
    private String modelId;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "最后更新时间")
    private LocalDateTime updateTime;

}
