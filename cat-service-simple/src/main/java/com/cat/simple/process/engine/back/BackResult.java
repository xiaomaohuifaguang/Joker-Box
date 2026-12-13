package com.cat.simple.process.engine.back;

/**
 * 驳回执行结果（由 {@link BackEngine} 返回给记录器，避免回写污染请求 DTO）
 */
public record BackResult(
        String targetNodeId,
        String targetNodeName
) {
}
