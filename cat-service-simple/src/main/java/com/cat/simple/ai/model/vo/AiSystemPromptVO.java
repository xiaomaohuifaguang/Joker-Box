package com.cat.simple.ai.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 系统提示词视图对象
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "AI 系统提示词视图对象")
public class AiSystemPromptVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "提示词 ID")
    private Integer id;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "提示词正文")
    private String prompt;

    @Schema(description = "创建人用户 ID")
    private String createBy;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

}
