package com.cat.simple.process.engine.hook;

import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.model.entity.ProcessInstanceDO;

/**
 * 流程生命周期扩展钩子统一上下文（替代旧版 5 个同构单字段 Context 类）
 */
public record ProcessHookContext(
        HandleTypeEnum handleType,
        ProcessInstanceDO instance,
        String taskId,
        String operatorUserId,
        String remark,
        Object request
) {
}
