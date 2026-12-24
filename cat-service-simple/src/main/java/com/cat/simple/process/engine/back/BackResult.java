package com.cat.simple.process.engine.back;

/**
 * 驳回执行结果（含目标节点、实际生效的重提流转策略与并行分支退回粒度）
 */
public record BackResult(
        String targetNodeId,
        String targetNodeName,
        String returnStrategy,
        String backParallelPolicy
) {

    public BackResult(String targetNodeId, String targetNodeName) {
        this(targetNodeId, targetNodeName, null, null);
    }

}
