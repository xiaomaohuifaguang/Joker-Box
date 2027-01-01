package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 任务办理页手动抄送入参
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "任务办理页手动抄送入参")
public class ProcessTaskCopyDTO extends ProcessTaskActionDTO {

    @NotNull(message = "抄送目标用户列表不能为空")
    @Schema(description = "抄送目标用户 ID 列表（至少包含 1 名用户）", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<Integer> targetUserIds;

}
