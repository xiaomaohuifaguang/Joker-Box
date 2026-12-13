package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.util.List;
import java.util.Map;

/**
 * 审批通过任务入参
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "审批通过任务入参")
public class ProcessTaskPassDTO extends ProcessTaskActionDTO {

    @Schema(description = "当前节点提交/修改的主表单数据（fieldId -> value）")
    private Map<String, Object> globalFormData;

    @Schema(description = "下一跳自选审批人映射（nodeId -> 所选用户 ID 列表）")
    private Map<String, List<Integer>> nodeCandidateUsersChoose;

}
