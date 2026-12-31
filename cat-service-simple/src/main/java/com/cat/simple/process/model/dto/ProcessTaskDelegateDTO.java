package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * 委派任务入参
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "委派任务入参")
public class ProcessTaskDelegateDTO extends ProcessTaskActionDTO {

    @NotNull(message = "委派目标用户 ID 不能为空")
    @Schema(description = "委派目标用户 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer targetUserId;

}
