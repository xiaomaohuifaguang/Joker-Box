package com.cat.simple.process.engine.action.handler;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.AbstractTaskActionHandler;
import com.cat.simple.process.engine.approval.AddSignState;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.ApprovalUserTaskParseHandler;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.approval.TaskAssigneeScopeResolver;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.model.dto.ProcessTaskAddSignDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.service.ProcessFormService;
import com.cat.simple.system.model.vo.UserSelectorVO;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.runtime.Execution;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 任务加签处理器（支持前加签、后加签依次审批链以及多实例节点并加签/顺序插队，零 DDL、零改 BPMN）
 */
@Component
public class AddSignTaskHandler extends AbstractTaskActionHandler<ProcessTaskAddSignDTO> {

    private final ObjectProvider<TaskService> taskServiceProvider;
    private final ObjectProvider<RuntimeService> runtimeServiceProvider;
    private final FlowableFacade flowableFacade;
    private final TaskAssigneeScopeResolver scopeResolver;
    private final ProcessFormService processFormService;

    public AddSignTaskHandler(ProcessGuard guard,
                              HandleInfoRecorder recorder,
                              ProcessHookDispatcher hookDispatcher,
                              ObjectProvider<TaskService> taskServiceProvider,
                              ObjectProvider<RuntimeService> runtimeServiceProvider,
                              FlowableFacade flowableFacade,
                              TaskAssigneeScopeResolver scopeResolver,
                              ProcessFormService processFormService) {
        super(guard, recorder, hookDispatcher);
        this.taskServiceProvider = taskServiceProvider;
        this.runtimeServiceProvider = runtimeServiceProvider;
        this.flowableFacade = flowableFacade;
        this.scopeResolver = scopeResolver;
        this.processFormService = processFormService;
    }

    @Override
    public Class<ProcessTaskAddSignDTO> requestType() {
        return ProcessTaskAddSignDTO.class;
    }

    @Override
    public HandleTypeEnum handleType() {
        return HandleTypeEnum.ADD_SIGN;
    }

    @Override
    protected Map<String, Object> doExecute(TaskExecutionContext ctx,
                                            ProcessTaskAddSignDTO request,
                                            String operatorUserId) {
        Task task = ctx.task();
        guard.assertNotInAddSign(task, "加签");

        ApprovalContext approvalCtx = flowableFacade.getApprovalContext(task);
        String addSignType = normalizeAddSignType(request.getAddSignType(), approvalCtx);
        List<UserSelectorVO> targets = scopeResolver.validateAndResolveAddSignTargets(
                task, approvalCtx, request.getTargetUserIds(), operatorUserId);

        if (request.getGlobalFormData() != null && !request.getGlobalFormData().isEmpty()) {
            ProcessInstanceDO instance = ctx.instance();
            ProcessDefinitionDO definition = guard.assertDefinitionNotPureDraft(instance.getProcessDefinitionId());
            processFormService.saveGlobalFormData(
                    instance.getId(),
                    definition.getId(),
                    instance.getProcessDefinitionVersion(),
                    task.getTaskDefinitionKey(),
                    request.getGlobalFormData(),
                    operatorUserId);
        }

        List<String> targetIdStrs = new ArrayList<>(targets.size());
        List<String> targetNames = new ArrayList<>(targets.size());
        for (UserSelectorVO target : targets) {
            String idStr = String.valueOf(target.getId());
            String displayName = StringUtils.hasText(target.getNickname())
                    ? target.getNickname()
                    : (StringUtils.hasText(target.getUsername()) ? target.getUsername() : idStr);
            targetIdStrs.add(idStr);
            targetNames.add(displayName);
        }

        switch (addSignType) {
            case ProcessConstants.ADD_SIGN_BEFORE ->
                    executeChainAddSign(task, ProcessConstants.ADD_SIGN_BEFORE, operatorUserId, targetIdStrs);
            case ProcessConstants.ADD_SIGN_AFTER -> {
                // 后加签：发起人等同先通过，先写 pass 记录再由父类写 add_sign 记录，确保「我已办」口径精准
                String passRemark = StringUtils.hasText(request.getRemark()) ? request.getRemark() : "同意并后加签";
                recorder.recordTaskHandle(
                        ctx.instance(), task, ctx.round(), operatorUserId, HandleTypeEnum.PASS, passRemark, null);
                executeChainAddSign(task, ProcessConstants.ADD_SIGN_AFTER, operatorUserId, targetIdStrs);
            }
            case ProcessConstants.ADD_SIGN_PARALLEL -> {
                if (approvalCtx != null && approvalCtx.isSequential()) {
                    executeSequentialParallelAddSign(task, targetIdStrs);
                } else {
                    executeConcurrentParallelAddSign(task, targetIdStrs);
                }
            }
            default -> throw new BaseBusinessException("不支持的加签方式: " + addSignType);
        }

        Map<String, Object> extra = new LinkedHashMap<>(4);
        extra.put("addSignType", addSignType);
        extra.put("fromUserId", operatorUserId);
        extra.put("targetUserIds", targetIdStrs);
        extra.put("targetUserNames", targetNames);
        return extra;
    }

    private void executeChainAddSign(Task task, String mode, String operatorUserId, List<String> targetIdStrs) {
        TaskService taskService = requireTaskService();
        List<String> pending = targetIdStrs.size() > 1
                ? targetIdStrs.subList(1, targetIdStrs.size())
                : List.of();
        AddSignState state = new AddSignState(mode, operatorUserId, pending);
        if (StringUtils.hasText(task.getOwner())) {
            // 清理历史已回复委派残留的 OWNER_，避免误导加签任务展示
            taskService.setOwner(task.getId(), null);
        }
        taskService.setVariableLocal(task.getId(), ProcessConstants.VAR_TASK_ADD_SIGN_STATE, state.toJson());
        taskService.setAssignee(task.getId(), targetIdStrs.get(0));
    }

    private void executeConcurrentParallelAddSign(Task task, List<String> targetIdStrs) {
        RuntimeService runtimeService = requireRuntimeService();
        String procInstId = task.getProcessInstanceId();
        String nodeId = task.getTaskDefinitionKey();
        for (String targetId : targetIdStrs) {
            runtimeService.addMultiInstanceExecution(
                    nodeId, procInstId, Map.of(ApprovalUserTaskParseHandler.ASSIGNEE_VARIABLE, targetId));
        }
        // 同步追加到 cachedAssignees_，保证退回重审名单一致
        appendMissingToCachedAssignees(runtimeService, procInstId, nodeId, targetIdStrs);
    }

    private void executeSequentialParallelAddSign(Task task, List<String> targetIdStrs) {
        RuntimeService runtimeService = requireRuntimeService();
        String procInstId = task.getProcessInstanceId();
        String nodeId = task.getTaskDefinitionKey();

        int loopCounter = CandidateResolver.toInt(runtimeService.getVariable(task.getExecutionId(), "loopCounter"));
        String overrideKey = ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + nodeId;
        String cacheKey = ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + nodeId;
        Object rawOverride = runtimeService.getVariable(procInstId, overrideKey);
        boolean usingOverride = rawOverride instanceof List<?> overrideList && !overrideList.isEmpty();
        String activeKey = usingOverride ? overrideKey : cacheKey;
        Object rawList = usingOverride ? rawOverride : runtimeService.getVariable(procInstId, cacheKey);

        List<String> updated = new ArrayList<>();
        if (rawList instanceof List<?> list) {
            for (Object item : list) {
                if (item != null) {
                    updated.add(String.valueOf(item));
                }
            }
        }
        if (updated.isEmpty() && StringUtils.hasText(task.getAssignee())) {
            updated.add(task.getAssignee());
        }
        int insertIdx = Math.min(Math.max(loopCounter + 1, 0), updated.size());
        updated.addAll(insertIdx, targetIdStrs);
        runtimeService.setVariable(procInstId, activeKey, updated);

        // 若处于 skip_approved 覆写名单中，同步将插队人员补入 cachedAssignees_，避免后续全员重审丢失
        if (usingOverride) {
            appendMissingToCachedAssignees(runtimeService, procInstId, nodeId, targetIdStrs);
        }

        // 同步递增多实例根执行的 nrOfInstances，使 Flowable 顺序多实例按新队列推进
        Execution childExec = runtimeService.createExecutionQuery()
                .executionId(task.getExecutionId())
                .singleResult();
        String miRootExecId = (childExec != null && StringUtils.hasText(childExec.getParentId()))
                ? childExec.getParentId()
                : task.getExecutionId();
        int currentTotal = CandidateResolver.toInt(runtimeService.getVariableLocal(miRootExecId, "nrOfInstances"));
        if (currentTotal <= 0) {
            currentTotal = CandidateResolver.toInt(runtimeService.getVariable(task.getExecutionId(), "nrOfInstances"));
        }
        runtimeService.setVariableLocal(miRootExecId, "nrOfInstances", currentTotal + targetIdStrs.size());
    }

    private void appendMissingToCachedAssignees(RuntimeService runtimeService,
                                                String procInstId,
                                                String nodeId,
                                                List<String> targetIdStrs) {
        String cacheKey = ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + nodeId;
        Object rawCached = runtimeService.getVariable(procInstId, cacheKey);
        if (!(rawCached instanceof List<?> list)) {
            return;
        }
        List<String> updated = new ArrayList<>(list.size() + targetIdStrs.size());
        for (Object item : list) {
            if (item != null) {
                updated.add(String.valueOf(item));
            }
        }
        for (String targetId : targetIdStrs) {
            if (!updated.contains(targetId)) {
                updated.add(targetId);
            }
        }
        runtimeService.setVariable(procInstId, cacheKey, updated);
    }

    private String normalizeAddSignType(String rawType, ApprovalContext approvalCtx) {
        if (!StringUtils.hasText(rawType)) {
            throw new BaseBusinessException("加签方式不能为空");
        }
        String trimmed = rawType.trim();
        if (!ProcessConstants.ADD_SIGN_BEFORE.equals(trimmed)
                && !ProcessConstants.ADD_SIGN_AFTER.equals(trimmed)
                && !ProcessConstants.ADD_SIGN_PARALLEL.equals(trimmed)) {
            throw new BaseBusinessException("不支持的加签方式: " + rawType);
        }
        if (approvalCtx == null) {
            throw new BaseBusinessException("当前节点未开启加签功能");
        }
        if (!approvalCtx.allowedAddSignTypes().contains(trimmed)) {
            throw new BaseBusinessException("当前审批节点模式不支持并加签，仅支持前加签或后加签");
        }
        return trimmed;
    }

    private TaskService requireTaskService() {
        TaskService service = taskServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        return service;
    }

    private RuntimeService requireRuntimeService() {
        RuntimeService service = runtimeServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 运行时服务未启用");
        }
        return service;
    }

}
