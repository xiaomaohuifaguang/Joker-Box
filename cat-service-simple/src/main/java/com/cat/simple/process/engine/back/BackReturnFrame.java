package com.cat.simple.process.engine.back;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Map;

/**
 * 退回重提直返栈单帧模型（以 JSON 数组形式持久化于 Flowable 流程变量 {@code backReturnStack}）
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BackReturnFrame(
        String targetNodeId,
        String returnToNodeId,
        String returnToNodeName,
        String returnAssignee,
        boolean gatewayGuardEnabled,
        Map<String, List<String>> gatewayOutgoingSnapshots,
        String branchScopeId
) {
}
