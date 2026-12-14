package com.cat.simple.process.engine.hook;

import com.cat.simple.process.enums.HandleTypeEnum;

import java.util.Set;

/**
 * 流程生命周期扩展钩子 SPI
 * <p>
 * 固定 3 个方法，不随流程动作增多而膨胀：
 * <ul>
 *   <li>{@link #supports()}：声明关注的动作集合；默认返回空集表示拦截全部动作；</li>
 *   <li>{@link #before(ProcessHookContext)}：动作执行前回调（事务内，抛出 {@code BaseBusinessException} 可阻断流转并回滚）；</li>
 *   <li>{@link #after(ProcessHookContext)}：动作执行后回调（事务内；外部副作用请包裹在 {@code TransactionUtils.afterCommit(...)} 中）。</li>
 * </ul>
 * </p>
 */
public interface ProcessLifecycleHook {

    /**
     * 声明当前钩子关注的动作类型；返回空集合（或 {@code null}）表示关注全部动作
     */
    default Set<HandleTypeEnum> supports() {
        return Set.of();
    }

    /**
     * 流程动作执行前回调
     */
    default void before(ProcessHookContext context) {
    }

    /**
     * 流程动作执行后回调
     */
    default void after(ProcessHookContext context) {
    }

}
