package com.cat.simple.process.engine.action;

import com.cat.simple.process.enums.HandleTypeEnum;

/**
 * 流程动作无状态处理器顶层契约
 * <p>
 * 每个流程动作实现为独立 Spring 单例 Bean（纯构造器注入），由 {@link ProcessActionDispatcher} 按入参类型自动路由。
 * </p>
 *
 * @param <P> 动作入参 DTO 类型
 * @param <R> 动作返回值类型
 */
public interface ProcessActionHandler<P, R> {

    /**
     * 当前处理器绑定的入参 DTO 类型（作为分发路由键）
     */
    Class<P> requestType();

    /**
     * 对应的流程处理动作枚举
     */
    HandleTypeEnum handleType();

    /**
     * 执行流程动作
     */
    R execute(P request, String operatorUserId);

}
