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

    @Schema(description = "重提后流转策略：normal / direct_return / choose_on_back")
    private String backReturnStrategy;

    @Schema(description = "是否开启直返网关防绕过")
    private boolean backGatewayGuard;

    @Schema(description = "并行分支退回粒度：collapse_all / current_branch_only / forbid_in_parallel")
    private String backParallelPolicy;

    @Schema(description = "当前无法执行驳回时的受阻原因（非空时前端置灰按钮并展示提示）")
    private String backBlockedReason;

    @Schema(description = "预计退回目标节点（prev / specific 且未受阻时返回，供确认弹窗提示）")
    private BackTargetNodeVO resolvedBackTarget;

    @Schema(description = "可驳回的目标节点列表")
    private List<BackTargetNodeVO> availableBackTargets;

}
