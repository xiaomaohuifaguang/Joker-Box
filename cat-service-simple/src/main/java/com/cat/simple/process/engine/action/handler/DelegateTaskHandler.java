package com.cat.simple.process.engine.action.handler;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.AbstractTaskActionHandler;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.TaskAssigneeScopeResolver;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.model.dto.ProcessTaskDelegateDTO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import org.flowable.engine.TaskService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 任务委派处理器（Flowable 原生 {@code delegateTask}：受托人回复后任务自动归还原委派人）
 */
@Component
public class DelegateTaskHandler extends AbstractTaskActionHandler<ProcessTaskDelegateDTO> {

    private final ObjectProvider<TaskService> taskServiceProvider;
    private final FlowableFacade flowableFacade;
    private final TaskAssigneeScopeResolver scopeResolver;

    public DelegateTaskHandler(ProcessGuard guard,
                               HandleInfoRecorder recorder,
                               ProcessHookDispatcher hookDispatcher,
                               ObjectProvider<TaskService> taskServiceProvider,
                               FlowableFacade flowableFacade,
                               TaskAssigneeScopeResolver scopeResolver) {
        super(guard, recorder, hookDispatcher);
        this.taskServiceProvider = taskServiceProvider;
        this.flowableFacade = flowableFacade;
        this.scopeResolver = scopeResolver;
    }

    @Override
    public Class<ProcessTaskDelegateDTO> requestType() {
        return ProcessTaskDelegateDTO.class;
    }

    @Override
    public HandleTypeEnum handleType() {
        return HandleTypeEnum.DELEGATE;
    }

    @Override
    protected Map<String, Object> doExecute(TaskExecutionContext ctx, ProcessTaskDelegateDTO request, String operatorUserId) {
        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (taskService == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        guard.assertNotInAddSign(ctx.task(), "委派");
        ApprovalContext approvalCtx = flowableFacade.getApprovalContext(ctx.task());
        UserSelectorVO target = scopeResolver.validateAndResolveTarget(
                ctx.task(), approvalCtx, ProcessConstants.ACTION_BUTTON_DELEGATE,
                request.getTargetUserId(), operatorUserId);

        String targetUserIdStr = String.valueOf(target.getId());
        if (!operatorUserId.equals(ctx.task().getOwner())) {
            // Flowable delegateTask 仅在 OWNER_ 为空时回写原办理人，显式覆盖防跨转办/二次委派归还错人
            taskService.setOwner(ctx.task().getId(), operatorUserId);
        }
        taskService.delegateTask(ctx.task().getId(), targetUserIdStr);

        String targetName = StringUtils.hasText(target.getNickname()) ? target.getNickname() : target.getUsername();
        Map<String, Object> extra = new LinkedHashMap<>(3);
        extra.put("fromUserId", operatorUserId);
        extra.put("toUserId", targetUserIdStr);
        extra.put("toUserName", targetName == null ? targetUserIdStr : targetName);
        return extra;
    }

}
