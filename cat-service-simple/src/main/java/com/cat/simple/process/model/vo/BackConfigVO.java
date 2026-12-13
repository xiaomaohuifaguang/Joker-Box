package com.cat.simple.process.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 节点驳回配置视图
 */
@Data
@Accessors(chain = true)
@Schema(description = "节点驳回配置")
public class BackConfigVO {

    @Schema(description = "是否允许驳回")
    private boolean allowBack;

    @Schema(description = "驳回方式：prev / specific / choose")
    private String backType;

    @Schema(description = "固定驳回目标节点 ID")
    private String backNodeId;

    @Schema(description = "回退后分配策略：auto / last_handler / reassign")
    private String backAssigneePolicy;

    @Schema(description = "可驳回的目标节点列表")
    private List<BackTargetNodeVO> availableBackTargets;

}
