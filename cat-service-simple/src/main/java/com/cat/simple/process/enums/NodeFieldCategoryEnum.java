package com.cat.simple.process.enums;

/**
 * 网关条件节点取值来源分类枚举
 * <p>
 * 后续扩展办理人部门/角色/上节点办理人等上下文变量时，在此补充枚举值并在条件取值解析层新增对应解析策略即可。
 * </p>
 */
public enum NodeFieldCategoryEnum {

    /** 动态表单字段值 */
    FORM_FIELD,
    /** Flowable 运行时流程变量 */
    PROCESS_VARIABLE

}
