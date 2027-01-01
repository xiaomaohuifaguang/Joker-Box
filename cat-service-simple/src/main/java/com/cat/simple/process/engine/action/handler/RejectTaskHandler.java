package com.cat.simple.process.engine.action.handler;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.AbstractTaskActionHandler;
import com.cat.simple.process.engine.approval.AddSignState;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.model.dto.ProcessTaskRejectDTO;
import org.flowable.engine.RuntimeService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 拒绝任务（终止流程）处理器
 */
@Component
public class RejectTaskHandler extends AbstractTaskActionHandler<ProcessTaskRejectDTO> {

    private final ObjectProvider<RuntimeService> runtimeServiceProvider;
    private final FlowableFacade flowableFacade;

    public RejectTaskHandler(ProcessGuard guard,
                             HandleInfoRecorder recorder,
                             ProcessHookDispatcher hookDispatcher,
                             ObjectProvider<RuntimeService> runtimeServiceProvider,
                             FlowableFacade flowableFacade) {
        super(guard, recorder, hookDispatcher);
        this.runtimeServiceProvider = runtimeServiceProvider;
        this.flowableFacade = flowableFacade;
    }

    @Override
    public Class<ProcessTaskRejectDTO> requestType() {
        return ProcessTaskRejectDTO.class;
    }

    @Override
    public HandleTypeEnum handleType() {
        return HandleTypeEnum.REJECT;
    }

    @Override
    protected Map<String, Object> doExecute(TaskExecutionContext ctx, ProcessTaskRejectDTO request, String operatorUserId) {
        RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
        if (runtimeService == null) {
            throw new BaseBusinessException("Flowable 运行时服务未启用");
        }
        AddSignState addSignState = guard.getTaskAddSignState(ctx.task().getId());
        if (addSignState != null) {
            ApprovalContext approvalCtx = flowableFacade.getApprovalContext(ctx.task());
            if (approvalCtx == null || !approvalCtx.actionButtons().contains(ProcessConstants.ACTION_BUTTON_REJECT)) {
                throw new BaseBusinessException("当前节点未开启拒绝功能");
            }
        }
        String reason = StringUtils.hasText(request.getRemark()) ? request.getRemark() : HandleTypeEnum.REJECT.getName();
        runtimeService.deleteProcessInstance(ctx.instance().getProcessInstanceId(), reason);
        if (addSignState != null) {
            Map<String, Object> extra = new LinkedHashMap<>(2);
            extra.put("addSignType", addSignState.mode());
            extra.put("addSignFromUserId", addSignState.fromUserId());
            return extra;
        }
        return null;
    }

}
