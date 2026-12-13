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

}
