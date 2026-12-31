package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * 审批中心·待办任务分页查询入参
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "审批中心任务分页查询入参")
public class ApprovalTaskQueryDTO extends ProcessQueryBaseDTO {

    @Schema(description = "任务视角：todo-待审批 / to_claim-待认领 / delegated-我委派的（缺省 todo）", example = "todo")
    private String tab;

}
