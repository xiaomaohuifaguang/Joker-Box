package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 回滚流程定义到指定历史版本入参
 */
@Data
@Accessors(chain = true)
@Schema(description = "流程定义回滚入参")
public class ProcessDefinitionRollbackDTO {

    @NotNull(message = "流程定义 ID 不能为空")
    @Schema(description = "流程定义 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer id;

    @NotBlank(message = "目标版本号不能为空")
    @Schema(description = "回滚目标版本号（如 1 / 2）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String version;

}
