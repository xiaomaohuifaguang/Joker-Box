package com.cat.simple.process.engine.action.handler;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessHookContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.enums.HandleTypeEnum;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.TaskService;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 系统免审自动通过处理器（由 {@code ApprovalTaskCreateListener} 在事务提交后以独立新事务触发）
 */
@Component
@RequiredArgsConstructor
public class AutoPassTaskHandler {

    private final ObjectProvider<TaskService> taskServiceProvider;
    private final ProcessGuard guard;
    private final HandleInfoRecorder recorder;
    private final ProcessHookDispatcher hookDispatcher;

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void execute(String taskId) {
        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (taskService == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        TaskExecutionContext ctx = guard.resolveSystemTaskContext(taskId);
        Task task = ctx.task();
        String remark = HandleTypeEnum.AUTO_PASS.getName() + "（审批人与申请人相同）";
        ProcessHookContext hookCtx = new ProcessHookContext(
                HandleTypeEnum.AUTO_PASS, ctx.instance(), task.getId(), task.getAssignee(), remark, taskId);

        hookDispatcher.before(hookCtx);
        taskService.complete(taskId);
        recorder.recordTaskHandle(
                ctx.instance(), task, ctx.round(), task.getAssignee(), HandleTypeEnum.AUTO_PASS, remark, null);
        hookDispatcher.after(hookCtx);
    }

}
