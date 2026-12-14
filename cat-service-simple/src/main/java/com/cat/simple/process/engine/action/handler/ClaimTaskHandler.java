package com.cat.simple.process.engine.action.handler;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.engine.action.AbstractTaskActionHandler;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.model.dto.ProcessTaskClaimDTO;
import org.flowable.engine.TaskService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 认领任务处理器
 */
@Component
public class ClaimTaskHandler extends AbstractTaskActionHandler<ProcessTaskClaimDTO> {

    private final ObjectProvider<TaskService> taskServiceProvider;

    public ClaimTaskHandler(ProcessGuard guard,
                            HandleInfoRecorder recorder,
                            ProcessHookDispatcher hookDispatcher,
                            ObjectProvider<TaskService> taskServiceProvider) {
        super(guard, recorder, hookDispatcher);
        this.taskServiceProvider = taskServiceProvider;
    }

    @Override
    public Class<ProcessTaskClaimDTO> requestType() {
        return ProcessTaskClaimDTO.class;
    }

    @Override
    public HandleTypeEnum handleType() {
        return HandleTypeEnum.CLAIM;
    }

    @Override
    protected TaskExecutionContext resolveContext(ProcessTaskClaimDTO request, String operatorUserId) {
        return guard.resolveCandidateTaskContext(request.getTaskId(), operatorUserId);
    }

    @Override
    protected Map<String, Object> doExecute(TaskExecutionContext ctx, ProcessTaskClaimDTO request, String operatorUserId) {
        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (taskService == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        taskService.claim(ctx.task().getId(), operatorUserId);
        return null;
    }

}
