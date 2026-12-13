package com.cat.simple.process.engine.gateway;

/**
 * 网关条件运算符函数式接口
 */
@FunctionalInterface
public interface ConditionOperator {

    /**
     * 比较实际值与目标值是否满足当前运算条件
     */
    boolean compare(Object actualValue, Object expectedValue);

}
