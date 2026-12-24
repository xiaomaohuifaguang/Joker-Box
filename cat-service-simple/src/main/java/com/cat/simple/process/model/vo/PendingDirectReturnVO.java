package com.cat.simple.process.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

/**
 * 当前待办命中直返栈时的前端提示视图
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "待直返目标提示")
public class PendingDirectReturnVO {

    @Schema(description = "提交后将直返的目标节点 ID")
    private String returnToNodeId;

    @Schema(description = "提交后将直返的目标节点名称")
    private String returnToNodeName;

    @Schema(description = "是否开启网关防绕过（true 时修改分支条件字段将自动降级按原流程重走）")
    private boolean gatewayGuardEnabled;

}
