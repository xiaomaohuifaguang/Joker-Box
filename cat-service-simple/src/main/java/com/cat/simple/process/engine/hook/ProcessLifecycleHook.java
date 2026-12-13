package com.cat.simple.process.engine.hook;

/**
 * 流程生命周期扩展钩子 SPI（各阶段均提供默认空实现，按需覆写）
 */
public interface ProcessLifecycleHook {

    default void beforeStart(ProcessHookContext context) {
    }

    default void afterStart(ProcessHookContext context) {
    }

    default void beforeClaim(ProcessHookContext context) {
    }

    default void afterClaim(ProcessHookContext context) {
    }

    default void beforePass(ProcessHookContext context) {
    }

    default void afterPass(ProcessHookContext context) {
    }

    default void beforeReject(ProcessHookContext context) {
    }

    default void afterReject(ProcessHookContext context) {
    }

    default void beforeBack(ProcessHookContext context) {
    }

    default void afterBack(ProcessHookContext context) {
    }

}
