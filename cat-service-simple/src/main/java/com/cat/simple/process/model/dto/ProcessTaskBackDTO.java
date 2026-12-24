package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * 驳回/退回任务入参
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "驳回任务入参")
public class ProcessTaskBackDTO extends ProcessTaskActionDTO {

    @Schema(description = "目标回退节点 ID（仅节点配置为 choose 自选模式时必填）")
    private String targetNodeId;

    @Schema(description = "重提后流转策略：normal / direct_return（仅节点配置为 choose_on_back 动态选择模式时必填）")
    private String returnStrategy;

}
