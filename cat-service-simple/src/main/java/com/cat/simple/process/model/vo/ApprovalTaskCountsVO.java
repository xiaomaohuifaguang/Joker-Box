package com.cat.simple.process.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 审批中心 Tab 角标计数视图
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "审批中心 Tab 角标计数")
public class ApprovalTaskCountsVO {

    @Schema(description = "待审批任务数")
    private long todo;

    @Schema(description = "待认领任务数")
    private long toClaim;

    @Schema(description = "我委派的待回复任务数")
    private long delegated;

    @Schema(description = "未读抄送数")
    private long unreadCc;

}
