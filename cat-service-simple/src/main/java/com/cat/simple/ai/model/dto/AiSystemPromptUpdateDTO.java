package com.cat.simple.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 修改 AI 系统提示词请求参数
 */
@Data
@Schema(description = "修改 AI 系统提示词请求参数")
public class AiSystemPromptUpdateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotNull(message = "提示词 ID 不能为空")
    @Schema(description = "提示词 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer id;

    @Schema(description = "提示词描述")
    private String description;

    @NotBlank(message = "提示词内容不能为空")
    @Schema(description = "提示词正文", requiredMode = Schema.RequiredMode.REQUIRED)
    private String prompt;

}
