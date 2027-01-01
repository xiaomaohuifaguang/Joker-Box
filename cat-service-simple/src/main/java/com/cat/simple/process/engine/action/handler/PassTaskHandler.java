package com.cat.simple.process.engine.action.handler;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.AbstractTaskActionHandler;
import com.cat.simple.process.engine.approval.AddSignState;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.engine.back.BackGatewayGuardSupport;
import com.cat.simple.process.engine.back.BackReturnFrame;
import com.cat.simple.process.engine.back.BackReturnStackManager;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 审批通过任务处理器（支持前/后加签链推进、多前置 {@code prev_choose} 聚合、重提直返栈消费与网关防绕过降级）
 */
@Component
public class PassTaskHandler extends AbstractTaskActionHandler<ProcessTaskPassDTO> {

    private static final String GATEWAY_DEGRADE_REASON = "表单条件字段变更导致网关路由变化，已自动转为按原流程重走";

    private final ObjectProvider<TaskService> taskServiceProvider;
    private final ProcessFormService processFormService;
    private final FlowableFacade flowableFacade;
    private final CandidateResolver candidateResolver;
    private final BackEngine backEngine;
    private final BackReturnStackManager stackManager;
    private final BackGatewayGuardSupport gatewayGuardSupport;

    @Autowired
    public PassTaskHandler(ProcessGuard guard,
                           HandleInfoRecorder recorder,
                           ProcessHookDispatcher hookDispatcher,
                           ObjectProvider<TaskService> taskServiceProvider,
                           ProcessFormService processFormService,
                           FlowableFacade flowableFacade,
                           CandidateResolver candidateResolver,
                           BackEngine backEngine,
                           BackReturnStackManager stackManager,
                           BackGatewayGuardSupport gatewayGuardSupport) {
        super(guard, recorder, hookDispatcher);
        this.taskServiceProvider = taskServiceProvider;
        this.processFormService = processFormService;
        this.flowableFacade = flowableFacade;
        this.candidateResolver = candidateResolver;
        this.backEngine = backEngine;
        this.stackManager = stackManager;
        this.gatewayGuardSupport = gatewayGuardSupport;
    }

    /**
     * 兼容旧构造器（不启用直返栈的纯单测使用）
     */
    public PassTaskHandler(ProcessGuard guard,
                           HandleInfoRecorder recorder,
                           ProcessHookDispatcher hookDispatcher,
                           ObjectProvider<TaskService> taskServiceProvider,
                           ProcessFormService processFormService,
                           FlowableFacade flowableFacade,
                           CandidateResolver candidateResolver) {
        this(guard, recorder, hookDispatcher, taskServiceProvider,
                processFormService, flowableFacade, candidateResolver, null, null, null);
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

        // 1. 处于前/后加签依次审批链中：按加签链推进或归还
        AddSignState addSignState = guard.getTaskAddSignState(task.getId());
        if (addSignState != null && addSignState.isBefore()) {
            advanceOrReturnBeforeAddSign(taskService, task, addSignState);
            return buildAddSignExtra(addSignState);
        }
        if (addSignState != null && addSignState.isAfter() && addSignState.hasPending()) {
            // 后加签非链尾：如遇下一跳 prev_choose(union) 可选累选提名，随后转交链上下一位加签人
            if (!CollectionUtils.isEmpty(request.getNodeCandidateUsersChoose())) {
                List<UserTask> nextUserTasks = flowableFacade.findNextUserTasks(
                        definition.getProcessKey(), instance.getProcessDefinitionVersion(), task.getTaskDefinitionKey());
                candidateResolver.resolveAndAccumulateChooseVariables(
                        task, nextUserTasks, request.getNodeCandidateUsersChoose(), false, false);
            }
            AddSignState nextState = addSignState.advance();
            taskService.setVariableLocal(task.getId(), ProcessConstants.VAR_TASK_ADD_SIGN_STATE, nextState.toJson());
            taskService.setAssignee(task.getId(), addSignState.nextAssignee());
            return buildAddSignExtra(addSignState);
        }
        if (addSignState != null && addSignState.isAfter()) {
            // 后加签链尾最后一人：清理加签状态后汇入正常节点完成/直返逻辑
            taskService.removeVariableLocal(task.getId(), ProcessConstants.VAR_TASK_ADD_SIGN_STATE);
        }

        // 2. 正常任务通过或后加签链尾完成
        boolean isMultiInstance = flowableFacade.isMultiInstance(task);
        ApprovalContext approvalCtx = isMultiInstance ? flowableFacade.getApprovalContext(task) : null;
        boolean willLeave = !isMultiInstance || candidateResolver.willLeaveNodeOnThisPass(task, approvalCtx, null);

        BackReturnFrame pendingFrame = backEngine == null ? null : backEngine.findPendingDirectReturnFrame(task);
        Map<String, Object> extra;
        if (pendingFrame != null) {
            extra = handleWithPendingDirectReturn(
                    taskService, instance, definition, task, request, pendingFrame, willLeave, isMultiInstance);
        } else {
            completeNormally(taskService, instance, definition, task, request, willLeave, isMultiInstance);
            extra = null;
        }
        if (addSignState != null) {
            Map<String, Object> merged = buildAddSignExtra(addSignState);
            if (extra != null) {
                merged.putAll(extra);
            }
            return merged;
        }
        return extra;
    }

    private void advanceOrReturnBeforeAddSign(TaskService taskService, Task task, AddSignState state) {
        AddSignState nextState = state.advance();
        if (nextState != null) {
            taskService.setVariableLocal(task.getId(), ProcessConstants.VAR_TASK_ADD_SIGN_STATE, nextState.toJson());
            taskService.setAssignee(task.getId(), state.nextAssignee());
        } else {
            taskService.removeVariableLocal(task.getId(), ProcessConstants.VAR_TASK_ADD_SIGN_STATE);
            taskService.setAssignee(task.getId(), state.fromUserId());
        }
    }

    private Map<String, Object> buildAddSignExtra(AddSignState state) {
        Map<String, Object> extra = new LinkedHashMap<>(2);
        extra.put("addSignType", state.mode());
        extra.put("addSignFromUserId", state.fromUserId());
        return extra;
    }

    private Map<String, Object> handleWithPendingDirectReturn(TaskService taskService,
                                                              ProcessInstanceDO instance,
                                                              ProcessDefinitionDO definition,
                                                              Task task,
                                                              ProcessTaskPassDTO request,
                                                              BackReturnFrame pendingFrame,
                                                              boolean willLeave,
                                                              boolean isMultiInstance) {
        // 多实例会签节点：若本次通过尚未满足离开条件，仅正常完成当前子任务，保留直返栈待节点真正离开时消费
        if (!willLeave) {
            if (pendingFrame.gatewayGuardEnabled() && !CollectionUtils.isEmpty(request.getNodeCandidateUsersChoose())) {
                List<UserTask> nextUserTasks = flowableFacade.findNextUserTasks(
                        definition.getProcessKey(), instance.getProcessDefinitionVersion(), task.getTaskDefinitionKey());
                candidateResolver.resolveAndAccumulateChooseVariables(
                        task, nextUserTasks, request.getNodeCandidateUsersChoose(), false, isMultiInstance);
            }
            taskService.complete(task.getId());
            return null;
        }

        boolean degraded = pendingFrame.gatewayGuardEnabled()
                && gatewayGuardSupport != null
                && gatewayGuardSupport.hasGatewayRouteChanged(
                        instance, task.getProcessDefinitionId(), pendingFrame.gatewayOutgoingSnapshots());

        if (!degraded) {
            if (stackManager != null) {
                stackManager.popMatching(task.getProcessInstanceId(), pendingFrame);
            }
            backEngine.directReturnToNode(task, instance, pendingFrame);
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("directReturned", true);
            extra.put("returnToNodeId", pendingFrame.returnToNodeId());
            extra.put("returnToNodeName", pendingFrame.returnToNodeName() == null ? "" : pendingFrame.returnToNodeName());
            return extra;
        }

        // 触发网关防绕过降级：清理受影响栈帧并按原流程正常推进（执行原下一跳 CHOOSE 选人校验）
        if (stackManager != null) {
            stackManager.clearBranch(task.getProcessInstanceId(), pendingFrame.branchScopeId());
        }
        completeNormally(taskService, instance, definition, task, request, true, isMultiInstance);
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("directReturnDegraded", true);
        extra.put("originalReturnToNodeId", pendingFrame.returnToNodeId());
        extra.put("originalReturnToNodeName", pendingFrame.returnToNodeName() == null ? "" : pendingFrame.returnToNodeName());
        extra.put("degradeReason", GATEWAY_DEGRADE_REASON);
        return extra;
    }

    private void completeNormally(TaskService taskService,
                                  ProcessInstanceDO instance,
                                  ProcessDefinitionDO definition,
                                  Task task,
                                  ProcessTaskPassDTO request,
                                  boolean willLeave,
                                  boolean isMultiInstance) {
        List<UserTask> nextUserTasks = flowableFacade.findNextUserTasks(
                definition.getProcessKey(), instance.getProcessDefinitionVersion(), task.getTaskDefinitionKey());
        Map<String, Object> variables = candidateResolver.resolveAndAccumulateChooseVariables(
                task, nextUserTasks, request.getNodeCandidateUsersChoose(), willLeave, isMultiInstance);
        taskService.complete(task.getId(), variables);
    }

}
