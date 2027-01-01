package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 标记单条抄送已读入参
 */
@Data
@Accessors(chain = true)
@Schema(description = "标记单条抄送已读入参")
public class ProcessCcReadDTO {

    @NotNull(message = "流程实例 ID 不能为空")
    @Schema(description = "流程实例业务 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer instanceId;

}
