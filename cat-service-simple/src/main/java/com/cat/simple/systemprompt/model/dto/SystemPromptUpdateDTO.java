package com.cat.simple.systemprompt.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 修改系统提示入参
 */
@Data
@Accessors(chain = true)
@Schema(description = "修改系统提示入参")
public class SystemPromptUpdateDTO {

    @NotNull(message = "系统提示 ID 不能为空")
    @Schema(description = "系统提示 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer id;

    @NotBlank(message = "系统提示消息不能为空")
    @Size(max = 1000, message = "系统提示消息长度不能超过 1000 个字符")
    @Schema(description = "系统提示消息", requiredMode = Schema.RequiredMode.REQUIRED)
    private String prompt;

    @NotNull(message = "截止生效时间不能为空")
    @Schema(description = "截止生效时间（yyyy-MM-dd HH:mm:ss）", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDateTime deadTime;

}
