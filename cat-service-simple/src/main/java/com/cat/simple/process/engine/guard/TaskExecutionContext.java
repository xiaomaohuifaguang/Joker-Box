package com.cat.simple.process.engine.guard;

import com.cat.simple.process.model.entity.ProcessInstanceDO;
import org.flowable.task.api.Task;

/**
 * 经由 {@link ProcessGuard} 校验并绑定后的任务执行上下文（杜绝任务与实例错绑越权）
 */
public record TaskExecutionContext(
        ProcessInstanceDO instance,
        Task task,
        Integer round
) {
}
