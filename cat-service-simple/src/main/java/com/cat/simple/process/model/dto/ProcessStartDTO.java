package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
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

    @Schema(description = "发起阶段自选抄送人 ID 列表（仅开始节点开启允许抄送时可用）")
    private List<Integer> ccUserIds;

    @Size(max = 500, message = "抄送附言长度不能超过 500 个字符")
    @Schema(description = "发起阶段手动抄送附言（可选，最长 500 字）")
    private String ccRemark;

}
