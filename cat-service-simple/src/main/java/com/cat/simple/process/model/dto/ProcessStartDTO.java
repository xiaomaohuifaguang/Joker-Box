package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.util.List;
import java.util.Map;

/**
 * 发起流程入参（支持直接发起或由草稿转发起）
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "发起流程入参")
public class ProcessStartDTO extends ProcessDraftSaveDTO {

    @Schema(description = "下一跳自选审批人映射（nodeId -> 所选用户 ID 列表）")
    private Map<String, List<Integer>> nodeCandidateUsersChoose;

}
