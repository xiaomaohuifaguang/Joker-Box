package com.cat.simple.process.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 申请中心 Tab 角标计数视图
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "申请中心 Tab 角标计数")
public class ApplicationCountsVO {

    @Schema(description = "驳回待重提任务数")
    private long pendingResubmit;

    @Schema(description = "草稿数")
    private long draft;

    @Schema(description = "审批中流程数")
    private long running;

}
