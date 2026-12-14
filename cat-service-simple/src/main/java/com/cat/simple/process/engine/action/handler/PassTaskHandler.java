package com.cat.simple.process.engine.action.handler;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.AbstractTaskActionHandler;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.model.dto.ProcessTaskPassDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.service.ProcessFormService;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.TaskService;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 审批通过任务处理器
 */
@Component
public class PassTaskHandler extends AbstractTaskActionHandler<ProcessTaskPassDTO> {

    private final ObjectProvider<TaskService> taskServiceProvider;
    private final ProcessFormService processFormService;
    private final FlowableFacade flowableFacade;
    private final CandidateResolver candidateResolver;

    public PassTaskHandler(ProcessGuard guard,
                           HandleInfoRecorder recorder,
                           ProcessHookDispatcher hookDispatcher,
                           ObjectProvider<TaskService> taskServiceProvider,
                           ProcessFormService processFormService,
                           FlowableFacade flowableFacade,
                           CandidateResolver candidateResolver) {
        super(guard, recorder, hookDispatcher);
        this.taskServiceProvider = taskServiceProvider;
        this.processFormService = processFormService;
        this.flowableFacade = flowableFacade;
        this.candidateResolver = candidateResolver;
    }

    @Override
    public Class<ProcessTaskPassDTO> requestType() {
        return ProcessTaskPassDTO.class;
    }

    @Override
    public HandleTypeEnum handleType() {
        return HandleTypeEnum.PASS;
    }

    @Override
    protected Map<String, Object> doExecute(TaskExecutionContext ctx, ProcessTaskPassDTO request, String operatorUserId) {
        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (taskService == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        ProcessInstanceDO instance = ctx.instance();
        Task task = ctx.task();
        ProcessDefinitionDO definition = guard.assertDefinitionNotPureDraft(instance.getProcessDefinitionId());

        if (request.getGlobalFormData() != null && !request.getGlobalFormData().isEmpty()) {
            processFormService.saveGlobalFormData(
                    instance.getId(),
                    definition.getId(),
                    instance.getProcessDefinitionVersion(),
                    task.getTaskDefinitionKey(),
                    request.getGlobalFormData(),
                    operatorUserId);
        }

        List<UserTask> nextUserTasks = flowableFacade.findNextUserTasks(
                definition.getProcessKey(), instance.getProcessDefinitionVersion(), task.getTaskDefinitionKey());
        Map<String, Object> variables = candidateResolver.resolveAndValidateChooseVariables(
                nextUserTasks, request.getNodeCandidateUsersChoose());

        taskService.complete(task.getId(), variables);
        return null;
    }

}
