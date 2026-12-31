package com.cat.simple.process.engine.action.handler;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.engine.action.AbstractTaskActionHandler;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.model.dto.ProcessTaskResolveDelegateDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.service.ProcessFormService;
import com.cat.simple.system.service.UserService;
import org.flowable.engine.TaskService;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 受托人回复委派任务处理器（按当前节点保存表单数据不强拦必填，并调用 {@code resolveTask} 归还原委派人）
 */
@Component
public class ResolveDelegateTaskHandler extends AbstractTaskActionHandler<ProcessTaskResolveDelegateDTO> {

    private final ObjectProvider<TaskService> taskServiceProvider;
    private final ProcessFormService processFormService;
    private final UserService userService;

    public ResolveDelegateTaskHandler(ProcessGuard guard,
                                      HandleInfoRecorder recorder,
                                      ProcessHookDispatcher hookDispatcher,
                                      ObjectProvider<TaskService> taskServiceProvider,
                                      ProcessFormService processFormService,
                                      UserService userService) {
        super(guard, recorder, hookDispatcher);
        this.taskServiceProvider = taskServiceProvider;
        this.processFormService = processFormService;
        this.userService = userService;
    }

    @Override
    public Class<ProcessTaskResolveDelegateDTO> requestType() {
        return ProcessTaskResolveDelegateDTO.class;
    }

    @Override
    public HandleTypeEnum handleType() {
        return HandleTypeEnum.RESOLVE_DELEGATE;
    }

    @Override
    protected TaskExecutionContext resolveContext(ProcessTaskResolveDelegateDTO request, String operatorUserId) {
        return guard.resolvePendingDelegatedTaskContext(request.getTaskId(), operatorUserId);
    }

    @Override
    protected Map<String, Object> doExecute(TaskExecutionContext ctx,
                                            ProcessTaskResolveDelegateDTO request,
                                            String operatorUserId) {
        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (taskService == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        ProcessInstanceDO instance = ctx.instance();
        Task task = ctx.task();

        if (request.getGlobalFormData() != null && !request.getGlobalFormData().isEmpty()) {
            ProcessDefinitionDO definition = guard.assertDefinitionNotPureDraft(instance.getProcessDefinitionId());
            processFormService.saveGlobalFormData(
                    instance.getId(),
                    definition.getId(),
                    instance.getProcessDefinitionVersion(),
                    task.getTaskDefinitionKey(),
                    request.getGlobalFormData(),
                    operatorUserId);
        }

        String ownerId = task.getOwner();
        taskService.resolveTask(task.getId());

        if (!StringUtils.hasText(ownerId)) {
            return null;
        }
        Map<String, Object> extra = new LinkedHashMap<>(2);
        extra.put("returnToUserId", ownerId);
        extra.put("returnToUserName", resolveUserDisplayName(ownerId));
        return extra;
    }

    private String resolveUserDisplayName(String userId) {
        try {
            Integer id = Integer.valueOf(userId.trim());
            return userService.getDisplayNamesByIds(List.of(id)).getOrDefault(id, userId);
        } catch (NumberFormatException ignored) {
            // 非数字系统账号兜底返回原 ID
            return userId;
        }
    }

}
