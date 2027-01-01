package com.cat.simple.process.engine.action.handler;

import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.AbstractTaskActionHandler;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.TaskAssigneeScopeResolver;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.engine.recorder.ProcessCcRecorder;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.model.dto.ProcessTaskCopyDTO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * 任务办理页手动抄送处理器（零任务状态与表单副作用，仅落库抄送收件箱并追加审批轨迹）
 */
@Component
public class CopyTaskHandler extends AbstractTaskActionHandler<ProcessTaskCopyDTO> {

    private final FlowableFacade flowableFacade;
    private final TaskAssigneeScopeResolver scopeResolver;
    private final ProcessCcRecorder ccRecorder;

    public CopyTaskHandler(ProcessGuard guard,
                           HandleInfoRecorder recorder,
                           ProcessHookDispatcher hookDispatcher,
                           FlowableFacade flowableFacade,
                           TaskAssigneeScopeResolver scopeResolver,
                           ProcessCcRecorder ccRecorder) {
        super(guard, recorder, hookDispatcher);
        this.flowableFacade = flowableFacade;
        this.scopeResolver = scopeResolver;
        this.ccRecorder = ccRecorder;
    }

    @Override
    public Class<ProcessTaskCopyDTO> requestType() {
        return ProcessTaskCopyDTO.class;
    }

    @Override
    public HandleTypeEnum handleType() {
        return HandleTypeEnum.COPY;
    }

    @Override
    protected Map<String, Object> doExecute(TaskExecutionContext ctx, ProcessTaskCopyDTO request, String operatorUserId) {
        ApprovalContext approvalCtx = flowableFacade.getApprovalContext(ctx.task());
        List<UserSelectorVO> targets = scopeResolver.validateAndResolveCopyTargets(
                ctx.task(), approvalCtx, request.getTargetUserIds(), operatorUserId);
        String nodeName = StringUtils.hasText(ctx.task().getName())
                ? ctx.task().getName()
                : ctx.task().getTaskDefinitionKey();
        return ccRecorder.upsertInboxAndBuildExtra(
                ctx.instance().getId(),
                ctx.task().getTaskDefinitionKey(),
                nodeName,
                ProcessConstants.CC_SOURCE_MANUAL,
                operatorUserId,
                request.getRemark(),
                targets);
    }

}
