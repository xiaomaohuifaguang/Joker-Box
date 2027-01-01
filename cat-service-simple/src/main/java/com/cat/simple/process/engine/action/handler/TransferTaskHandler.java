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
import com.cat.simple.process.model.dto.ProcessTaskTransferDTO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import org.flowable.engine.TaskService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 任务转办处理器（移交当前办理人，原办理人不再参与本任务）
 */
@Component
public class TransferTaskHandler extends AbstractTaskActionHandler<ProcessTaskTransferDTO> {

    private final ObjectProvider<TaskService> taskServiceProvider;
    private final FlowableFacade flowableFacade;
    private final TaskAssigneeScopeResolver scopeResolver;

    public TransferTaskHandler(ProcessGuard guard,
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
    public Class<ProcessTaskTransferDTO> requestType() {
        return ProcessTaskTransferDTO.class;
    }

    @Override
    public HandleTypeEnum handleType() {
        return HandleTypeEnum.TRANSFER;
    }

    @Override
    protected Map<String, Object> doExecute(TaskExecutionContext ctx, ProcessTaskTransferDTO request, String operatorUserId) {
        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (taskService == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        guard.assertNotInAddSign(ctx.task(), "转办");
        ApprovalContext approvalCtx = flowableFacade.getApprovalContext(ctx.task());
        UserSelectorVO target = scopeResolver.validateAndResolveTarget(
                ctx.task(), approvalCtx, ProcessConstants.ACTION_BUTTON_TRANSFER,
                request.getTargetUserId(), operatorUserId);

        String targetUserIdStr = String.valueOf(target.getId());
        if (StringUtils.hasText(ctx.task().getOwner())) {
            // 清理前序已回复委派残留的 OWNER_，避免转办后新办理人任务仍挂载旧委派人
            taskService.setOwner(ctx.task().getId(), null);
        }
        taskService.setAssignee(ctx.task().getId(), targetUserIdStr);

        String targetName = StringUtils.hasText(target.getNickname()) ? target.getNickname() : target.getUsername();
        Map<String, Object> extra = new LinkedHashMap<>(3);
        extra.put("fromUserId", operatorUserId);
        extra.put("toUserId", targetUserIdStr);
        extra.put("toUserName", targetName == null ? targetUserIdStr : targetName);
        return extra;
    }

}
