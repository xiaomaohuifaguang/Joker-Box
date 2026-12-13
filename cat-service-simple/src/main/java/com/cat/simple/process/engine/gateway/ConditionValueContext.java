package com.cat.simple.process.engine.gateway;

import java.util.Collections;
import java.util.Map;

/**
 * 网关条件求值上下文，聚合表单字段值与流程变量（便于后续平滑扩展更多变量源）
 */
public record ConditionValueContext(
        Map<String, Object> globalFormValues,
        Map<String, Object> processVariables
) {

    public ConditionValueContext {
        globalFormValues = globalFormValues == null ? Collections.emptyMap() : globalFormValues;
        processVariables = processVariables == null ? Collections.emptyMap() : processVariables;
    }

}
