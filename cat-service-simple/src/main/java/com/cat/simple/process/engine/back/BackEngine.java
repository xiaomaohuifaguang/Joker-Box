package com.cat.simple.process.engine.back;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.bpmn.BpmnModelGetter;
import com.cat.simple.process.enums.BackAssigneePolicyEnum;
import com.cat.simple.process.enums.BackReturnStrategyEnum;
import com.cat.simple.process.enums.BackTypeEnum;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.enums.MultiInstanceBackPolicyEnum;
import com.cat.simple.process.enums.ParallelBackPolicyEnum;
import com.cat.simple.process.mapper.ProcessHandleInfoMapper;
import com.cat.simple.process.model.dto.ProcessTaskBackDTO;
import com.cat.simple.process.model.entity.ProcessHandleInfoDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.model.vo.BackConfigVO;
import com.cat.simple.process.model.vo.BackTargetNodeVO;
import com.cat.simple.process.model.vo.PendingDirectReturnVO;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.HistoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricActivityInstance;
import org.flowable.engine.runtime.Execution;
import org.flowable.task.api.Task;
import org.flowable.task.api.history.HistoricTaskInstance;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 流程任务驳回/退回核心引擎
 * <p>
 * 支持 {@code prev / specific / choose} 三种目标模式、不可逆节点截断与自选白名单、
 * {@code normal / direct_return / choose_on_back} 栈式重提直返与网关防绕过、
 * 会签 {@code re_approve_all / skip_approved} 重审粒度以及并行分支 {@code collapse_all / current_branch_only / forbid_in_parallel} 控制。
 * </p>
 */
@Slf4j
@Component
public class BackEngine {

    private final FlowableFacade flowableFacade;
    private final BpmnModelGetter bpmnModelGetter;
    private final CandidateResolver candidateResolver;
    private final ObjectProvider<HistoryService> historyServiceProvider;
    private final ObjectProvider<RuntimeService> runtimeServiceProvider;
    private final ObjectProvider<TaskService> taskServiceProvider;
    private final BackReturnStackManager stackManager;
    private final BackGatewayGuardSupport gatewayGuardSupport;
    private final ProcessHandleInfoMapper handleInfoMapper;

    @Autowired
    public BackEngine(FlowableFacade flowableFacade,
                      BpmnModelGetter bpmnModelGetter,
                      CandidateResolver candidateResolver,
                      ObjectProvider<HistoryService> historyServiceProvider,
                      ObjectProvider<RuntimeService> runtimeServiceProvider,
                      ObjectProvider<TaskService> taskServiceProvider,
                      BackReturnStackManager stackManager,
                      BackGatewayGuardSupport gatewayGuardSupport,
                      ProcessHandleInfoMapper handleInfoMapper) {
        this.flowableFacade = flowableFacade;
        this.bpmnModelGetter = bpmnModelGetter;
        this.candidateResolver = candidateResolver;
        this.historyServiceProvider = historyServiceProvider;
        this.runtimeServiceProvider = runtimeServiceProvider;
        this.taskServiceProvider = taskServiceProvider;
        this.stackManager = stackManager;
        this.gatewayGuardSupport = gatewayGuardSupport;
        this.handleInfoMapper = handleInfoMapper;
    }

    /**
     * 兼容历史调用签名（无实例与策略入参，默认 {@code normal}）
     */
    public BackResult back(Task task, String requestedTargetNodeId) {
        ProcessTaskBackDTO dto = new ProcessTaskBackDTO();
        dto.setTargetNodeId(requestedTargetNodeId);
        return back(task, dto, null, null);
    }

    /**
     * 执行任务驳回并返回目标节点及生效策略（不修改入参 DTO）
     */
    public BackResult back(Task task,
                           ProcessTaskBackDTO request,
                           ProcessInstanceDO instance,
                           String operatorUserId) {
        ApprovalContext currentCtx = flowableFacade.getApprovalContext(task);
        BackConfigVO config = flowableFacade.toBackConfig(currentCtx);
        if (!config.isAllowBack()) {
            throw new BaseBusinessException("当前节点未开启驳回功能");
        }
        BackTypeEnum backType = BackTypeEnum.of(config.getBackType());
        if (backType == null) {
            throw new BaseBusinessException("不支持的驳回方式: " + config.getBackType());
        }

        BackReturnStrategyEnum effectiveReturnStrategy = resolveEffectiveReturnStrategy(currentCtx, request);
        ParallelBackPolicyEnum parallelPolicy = currentCtx.resolvedBackParallelPolicy();

        if (parallelPolicy == ParallelBackPolicyEnum.FORBID_IN_PARALLEL && hasParallelActiveBranches(task)) {
            throw new BaseBusinessException("当前流程存在并行进行中的分支，配置禁止退回");
        }

        BpmnModel model = bpmnModelGetter.getBpmnModel(task.getProcessDefinitionId());
        BpmnModelGetter.ParallelBranchScope branchScope = parallelPolicy == ParallelBackPolicyEnum.CURRENT_BRANCH_ONLY
                ? bpmnModelGetter.findParallelBranchScope(model, task.getTaskDefinitionKey())
                : null;

        String requestedTargetNodeId = request == null ? null : request.getTargetNodeId();
        UserTask targetUserTask = resolveTargetUserTask(task, currentCtx, config, backType, model, branchScope,
                requestedTargetNodeId, queryFinishedUserTasksDesc(task.getProcessInstanceId()));
        String targetNodeId = targetUserTask.getId();
        assertTargetNodeNotActive(task.getProcessInstanceId(), targetNodeId);

        BackAssigneePolicyEnum assigneePolicy = resolvePolicy(config.getBackAssigneePolicy());
        boolean targetMultiInstance = flowableFacade.isMultiInstance(task.getProcessDefinitionId(), targetNodeId);
        prepareMultiInstanceBackVariables(task, instance, targetUserTask, targetMultiInstance, assigneePolicy);

        // 先维护直返栈与网关快照（在执行迁移前以当前表单和变量为准快照中间网关）
        String branchScopeId = branchScope == null ? null : branchScope.branchEntryFlowId();
        boolean moveSingleBranch = parallelPolicy == ParallelBackPolicyEnum.CURRENT_BRANCH_ONLY && branchScope != null;
        updateReturnStackOnBack(task, instance, currentCtx, targetUserTask, effectiveReturnStrategy,
                operatorUserId, branchScopeId, !moveSingleBranch);

        clearChooseUnionVariables(task.getProcessInstanceId(), task.getTaskDefinitionKey(), targetNodeId);
        moveExecutionsToTarget(task, targetNodeId, moveSingleBranch);
        reassignAfterBack(task.getProcessInstanceId(), targetUserTask, targetMultiInstance, assigneePolicy);

        return new BackResult(targetNodeId, targetUserTask.getName(),
                effectiveReturnStrategy.getCode(), parallelPolicy.getCode());
    }

    /**
     * 供 {@code PassTaskHandler} 触发重提直返：迁移当前节点（或其多实例父执行）至当初发起驳回的节点并恢复办理人；
     * 若直返目标为多实例会签节点，同步遵循其 {@code backMultiInstancePolicy = skip_approved} 配置
     */
    public void directReturnToNode(Task currentTask, ProcessInstanceDO instance, BackReturnFrame frame) {
        String procInstId = currentTask.getProcessInstanceId();
        String returnToNodeId = frame.returnToNodeId();
        assertTargetNodeNotActive(procInstId, returnToNodeId);

        BpmnModel model = bpmnModelGetter.getBpmnModel(currentTask.getProcessDefinitionId());
        FlowElement element = BpmnModelGetter.findFlowElement(model, returnToNodeId);
        if (!(element instanceof UserTask returnUserTask)) {
            throw new BaseBusinessException("直返目标节点不存在或非用户任务: " + returnToNodeId);
        }

        // 清理当前节点可能残留的 skip_approved 折算、覆写与 prev_choose 并集累选变量
        requireRuntimeService().removeVariable(
                procInstId, ProcessConstants.VAR_MI_PRE_APPROVED_PREFIX + currentTask.getTaskDefinitionKey());
        requireRuntimeService().removeVariable(
                procInstId, ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + currentTask.getTaskDefinitionKey());
        clearChooseUnionVariables(procInstId, currentTask.getTaskDefinitionKey(), returnToNodeId);

        boolean targetMultiInstance = flowableFacade.isMultiInstance(currentTask.getProcessDefinitionId(), returnToNodeId);
        if (targetMultiInstance) {
            prepareMultiInstanceBackVariables(currentTask, instance, returnUserTask, true, BackAssigneePolicyEnum.AUTO);
        }

        // 直返只迁移当前节点自身执行（含多实例父执行），不动无关并行分支
        String movableExecId = resolveMovableExecutionId(currentTask);
        requireRuntimeService().createChangeActivityStateBuilder()
                .processInstanceId(procInstId)
                .moveExecutionToActivityId(movableExecId, returnToNodeId)
                .changeState();

        if (!targetMultiInstance) {
            ApprovalContext targetCtx = ApprovalContext.from(returnUserTask);
            if (targetCtx == null || !targetCtx.isClaim()) {
                Task newTask = requireTaskService().createTaskQuery()
                        .processInstanceId(procInstId)
                        .taskDefinitionKey(returnToNodeId)
                        .singleResult();
                if (newTask != null) {
                    String assignee = StringUtils.hasText(frame.returnAssignee())
                            ? frame.returnAssignee()
                            : resolveSingleAssignee(newTask, targetCtx, BackAssigneePolicyEnum.AUTO);
                    if (StringUtils.hasText(assignee)) {
                        requireTaskService().setAssignee(newTask.getId(), assignee);
                    }
                }
            }
        }
    }

    /**
     * 统一构建当前任务的驳回配置（含受阻原因、固定预计目标预览与过滤后的自选目标列表）
     */
    public BackConfigVO buildBackConfig(String taskId) {
        Task task = requireTaskService().createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new BaseBusinessException("任务不存在: " + taskId);
        }
        return buildBackConfig(task);
    }

    /**
     * 统一构建当前任务的驳回配置（与 {@link #back} 共用同一套校验与过滤口径）
     */
    public BackConfigVO buildBackConfig(Task task) {
        return buildBackConfig(task, null, null);
    }

    /**
     * 统一构建当前任务的驳回配置，可复用调用方已加载的活跃任务与历史活动集合，避免重复查询 Flowable 表
     */
    public BackConfigVO buildBackConfig(Task task,
                                        List<Task> activeTasks,
                                        List<HistoricActivityInstance> allHistoricActivities) {
        ApprovalContext ctx = flowableFacade.getApprovalContext(task);
        BackConfigVO config = flowableFacade.toBackConfig(ctx);
        if (!config.isAllowBack() || ctx == null) {
            return config;
        }
        BackTypeEnum backType = BackTypeEnum.of(config.getBackType());
        if (backType == null) {
            return config.setBackBlockedReason("不支持的驳回方式: " + config.getBackType());
        }

        ParallelBackPolicyEnum parallelPolicy = ctx.resolvedBackParallelPolicy();
        if (parallelPolicy == ParallelBackPolicyEnum.FORBID_IN_PARALLEL && hasParallelActiveBranches(task, activeTasks)) {
            return config.setBackBlockedReason("当前流程存在并行进行中的分支，配置禁止退回")
                    .setAvailableBackTargets(List.of());
        }

        BpmnModel model = bpmnModelGetter.getBpmnModel(task.getProcessDefinitionId());
        BpmnModelGetter.ParallelBranchScope branchScope = parallelPolicy == ParallelBackPolicyEnum.CURRENT_BRANCH_ONLY
                ? bpmnModelGetter.findParallelBranchScope(model, task.getTaskDefinitionKey())
                : null;
        List<HistoricActivityInstance> finishedHistory = allHistoricActivities != null
                ? extractFinishedUserTasksDesc(allHistoricActivities)
                : queryFinishedUserTasksDesc(task.getProcessInstanceId());

        if (backType == BackTypeEnum.CHOOSE) {
            IrreversibleScan scan = scanReachableHistoryBeforeIrreversible(task, model, finishedHistory);
            List<BackTargetNodeVO> targets = collectAvailableChooseTargets(task, ctx, scan, branchScope, activeTasks);
            config.setAvailableBackTargets(targets);
            if (targets.isEmpty()) {
                config.setBackBlockedReason(resolveNoTargetReason(scan));
            }
            return config;
        }

        // PREV / SPECIFIC：预解析目标并给出预计目标名称或具体受阻原因
        try {
            UserTask target = resolveTargetUserTask(task, ctx, config, backType, model, branchScope, null, finishedHistory);
            assertTargetNodeNotActive(task.getProcessInstanceId(), target.getId(), activeTasks);
            config.setResolvedBackTarget(new BackTargetNodeVO(target.getId(), target.getName()));
        } catch (BaseBusinessException ex) {
            config.setBackBlockedReason(ex.getMessage());
        }
        return config;
    }

    /**
     * 查询当前任务可退回的目标节点列表（已按不可逆截断、白名单交集与同分支规则过滤）
     */
    public List<BackTargetNodeVO> getAvailableBackTargets(String taskId) {
        Task task = requireTaskService().createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new BaseBusinessException("任务不存在: " + taskId);
        }
        ApprovalContext ctx = flowableFacade.getApprovalContext(task);
        BpmnModel model = bpmnModelGetter.getBpmnModel(task.getProcessDefinitionId());
        ParallelBackPolicyEnum parallelPolicy = ctx == null
                ? ParallelBackPolicyEnum.COLLAPSE_ALL
                : ctx.resolvedBackParallelPolicy();
        if (parallelPolicy == ParallelBackPolicyEnum.FORBID_IN_PARALLEL && hasParallelActiveBranches(task)) {
            return List.of();
        }
        BpmnModelGetter.ParallelBranchScope branchScope = parallelPolicy == ParallelBackPolicyEnum.CURRENT_BRANCH_ONLY
                ? bpmnModelGetter.findParallelBranchScope(model, task.getTaskDefinitionKey())
                : null;
        List<HistoricActivityInstance> finishedHistory = queryFinishedUserTasksDesc(task.getProcessInstanceId());
        IrreversibleScan scan = scanReachableHistoryBeforeIrreversible(task, model, finishedHistory);
        return collectAvailableChooseTargets(task, ctx, scan, branchScope, null);
    }

    /**
     * 查找当前待办任务命中的栈顶直返帧（无匹配返回 {@code null}）
     */
    public BackReturnFrame findPendingDirectReturnFrame(Task task) {
        if (task == null || stackManager == null) {
            return null;
        }
        String branchScopeId = resolveCurrentBranchScopeId(task);
        return stackManager.peekMatching(task.getProcessInstanceId(), task.getTaskDefinitionKey(), branchScopeId);
    }

    /**
     * 获取当前待办任务的前端待直返提示视图（无待直返时返回 {@code null}）
     */
    public PendingDirectReturnVO getPendingDirectReturn(Task task) {
        return toPendingDirectReturnVO(findPendingDirectReturnFrame(task));
    }

    /**
     * 基于已批量读取的流程变量获取待直返提示视图（无 {@code backReturnStack} 时直接零开销返回 {@code null}）
     */
    public PendingDirectReturnVO getPendingDirectReturn(Task task, Map<String, Object> processVariables) {
        if (task == null || stackManager == null) {
            return null;
        }
        if (processVariables == null) {
            return getPendingDirectReturn(task);
        }
        if (processVariables.get(ProcessConstants.VAR_BACK_RETURN_STACK) == null) {
            return null;
        }
        String branchScopeId = resolveCurrentBranchScopeId(task);
        return toPendingDirectReturnVO(
                stackManager.peekMatching(processVariables, task.getTaskDefinitionKey(), branchScopeId));
    }

    private PendingDirectReturnVO toPendingDirectReturnVO(BackReturnFrame frame) {
        if (frame == null) {
            return null;
        }
        return new PendingDirectReturnVO(
                frame.returnToNodeId(),
                frame.returnToNodeName(),
                frame.gatewayGuardEnabled());
    }

    private String resolveCurrentBranchScopeId(Task task) {
        if (task == null || !StringUtils.hasText(task.getProcessDefinitionId())) {
            return null;
        }
        BpmnModel model = bpmnModelGetter.getBpmnModel(task.getProcessDefinitionId());
        BpmnModelGetter.ParallelBranchScope scope = bpmnModelGetter.findParallelBranchScope(model, task.getTaskDefinitionKey());
        return scope == null ? null : scope.branchEntryFlowId();
    }

    /* ========== 目标解析与不可逆/并行过滤 ========== */

    private void clearChooseUnionVariables(String procInstId, String... nodeIds) {
        RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
        if (runtimeService == null || !StringUtils.hasText(procInstId) || nodeIds == null || nodeIds.length == 0) {
            return;
        }
        Map<String, Object> vars = runtimeService.getVariables(procInstId);
        if (CollectionUtils.isEmpty(vars)) {
            return;
        }
        List<String> toRemove = new ArrayList<>();
        for (String key : vars.keySet()) {
            for (String nodeId : nodeIds) {
                if (StringUtils.hasText(nodeId)
                        && key.startsWith(ProcessConstants.VAR_CHOOSE_UNION_PREFIX + nodeId + "_")) {
                    toRemove.add(key);
                    break;
                }
            }
        }
        if (!toRemove.isEmpty()) {
            runtimeService.removeVariables(procInstId, toRemove);
        }
    }

    private BackReturnStrategyEnum resolveEffectiveReturnStrategy(ApprovalContext ctx, ProcessTaskBackDTO request) {
        BackReturnStrategyEnum configured = ctx.resolvedBackReturnStrategy();
        if (configured != BackReturnStrategyEnum.CHOOSE_ON_BACK) {
            return configured;
        }
        String requested = request == null ? null : request.getReturnStrategy();
        BackReturnStrategyEnum chosen = BackReturnStrategyEnum.of(requested);
        if (chosen != BackReturnStrategyEnum.NORMAL && chosen != BackReturnStrategyEnum.DIRECT_RETURN) {
            throw new BaseBusinessException("当前节点需选择重提后流转策略（normal 或 direct_return）");
        }
        return chosen;
    }

    private UserTask resolveTargetUserTask(Task task,
                                           ApprovalContext currentCtx,
                                           BackConfigVO config,
                                           BackTypeEnum backType,
                                           BpmnModel model,
                                           BpmnModelGetter.ParallelBranchScope branchScope,
                                           String requestedTargetNodeId,
                                           List<HistoricActivityInstance> finishedHistory) {
        IrreversibleScan scan = scanReachableHistoryBeforeIrreversible(task, model, finishedHistory);

        String targetNodeId = switch (backType) {
            case PREV -> resolvePreviousNodeId(task, scan);
            case SPECIFIC -> resolveSpecificNodeId(task, config, model, scan);
            case CHOOSE -> resolveChooseNodeId(task, currentCtx, model, scan, requestedTargetNodeId);
        };

        FlowElement element = BpmnModelGetter.findFlowElement(model, targetNodeId);
        if (!(element instanceof UserTask userTask)) {
            throw new BaseBusinessException("驳回目标节点不存在或非用户任务: " + targetNodeId);
        }
        assertNotIrreversibleTarget(userTask);
        assertParallelBlockSafe(model, task.getTaskDefinitionKey(), userTask);
        if (branchScope != null && !branchScope.branchNodeIds().contains(targetNodeId)) {
            String targetName = StringUtils.hasText(userTask.getName()) ? userTask.getName() : targetNodeId;
            throw new BaseBusinessException("当前节点配置为仅限同分支退回，无法跨并行网关退回至[" + targetName + "]");
        }
        return userTask;
    }

    private String resolvePreviousNodeId(Task task, IrreversibleScan scan) {
        for (BackTargetNodeVO item : scan.reachableTargets().values()) {
            if (!item.getNodeId().equals(task.getTaskDefinitionKey())) {
                return item.getNodeId();
            }
        }
        if (StringUtils.hasText(scan.blockingIrreversibleNodeName())) {
            throw new BaseBusinessException("路径中已流经不可逆节点 [" + scan.blockingIrreversibleNodeName() + "]，无法继续退回");
        }
        throw new BaseBusinessException("没有可驳回的上级节点");
    }

    private String resolveSpecificNodeId(Task currentTask, BackConfigVO config, BpmnModel model, IrreversibleScan scan) {
        if (!StringUtils.hasText(config.getBackNodeId())) {
            throw new BaseBusinessException("当前节点未配置固定驳回目标节点");
        }
        String targetId = config.getBackNodeId().trim();
        FlowElement el = BpmnModelGetter.findFlowElement(model, targetId);
        if (el instanceof UserTask ut) {
            assertNotIrreversibleTarget(ut);
            assertParallelBlockSafe(model, currentTask.getTaskDefinitionKey(), ut);
        }
        Set<String> strictUpstream = bpmnModelGetter.collectStrictUpstreamNodeIds(model, currentTask.getTaskDefinitionKey());
        if (!strictUpstream.contains(targetId)) {
            String targetName = el != null && StringUtils.hasText(el.getName()) ? el.getName() : targetId;
            throw new BaseBusinessException("固定驳回目标 [" + targetName + "] 不在当前节点的严格前置上游路径中");
        }
        // 若目标节点位于被不可逆节点截断的历史中，拦截跨过不可逆节点的退回
        if (scan.blockedHistoricIds().contains(targetId)) {
            throw new BaseBusinessException("路径中已流经不可逆节点 [" + scan.blockingIrreversibleNodeName() + "]，无法跨过退回");
        }
        return targetId;
    }

    private String resolveChooseNodeId(Task task,
                                       ApprovalContext currentCtx,
                                       BpmnModel model,
                                       IrreversibleScan scan,
                                       String requestedTargetNodeId) {
        if (!StringUtils.hasText(requestedTargetNodeId)) {
            throw new BaseBusinessException("请选择驳回目标节点");
        }
        String targetId = requestedTargetNodeId.trim();
        if (targetId.equals(task.getTaskDefinitionKey())) {
            throw new BaseBusinessException("不能退回到当前节点自身");
        }
        FlowElement el = BpmnModelGetter.findFlowElement(model, targetId);
        if (el instanceof UserTask ut) {
            assertNotIrreversibleTarget(ut);
            assertParallelBlockSafe(model, task.getTaskDefinitionKey(), ut);
        }
        if (scan.blockedHistoricIds().contains(targetId)) {
            throw new BaseBusinessException("路径中已流经不可逆节点 [" + scan.blockingIrreversibleNodeName() + "]，无法跨过退回");
        }
        if (!scan.reachableTargets().containsKey(targetId)) {
            throw new BaseBusinessException("无效的回退目标节点（非严格上游或历史未经过）: " + targetId);
        }
        List<String> whitelist = currentCtx == null ? List.of() : currentCtx.backCandidateNodeIds();
        if (!CollectionUtils.isEmpty(whitelist) && !whitelist.contains(targetId)) {
            throw new BaseBusinessException("所选目标节点不在允许的退回白名单范围内: " + targetId);
        }
        return targetId;
    }

    private List<BackTargetNodeVO> collectAvailableChooseTargets(Task task,
                                                                 ApprovalContext ctx,
                                                                 IrreversibleScan scan,
                                                                 BpmnModelGetter.ParallelBranchScope branchScope,
                                                                 List<Task> activeTasks) {
        List<Task> effectiveActive = activeTasks != null
                ? activeTasks
                : requireTaskService().createTaskQuery().processInstanceId(task.getProcessInstanceId()).list();
        Set<String> activeKeys = effectiveActive.stream()
                .map(Task::getTaskDefinitionKey)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());
        List<String> whitelist = ctx == null ? List.of() : ctx.backCandidateNodeIds();

        List<BackTargetNodeVO> result = new ArrayList<>();
        for (BackTargetNodeVO candidate : scan.reachableTargets().values()) {
            String nodeId = candidate.getNodeId();
            if (nodeId.equals(task.getTaskDefinitionKey()) || activeKeys.contains(nodeId)) {
                continue;
            }
            if (!CollectionUtils.isEmpty(whitelist) && !whitelist.contains(nodeId)) {
                continue;
            }
            if (branchScope != null && !branchScope.branchNodeIds().contains(nodeId)) {
                continue;
            }
            result.add(candidate);
        }
        return result;
    }

    private String resolveNoTargetReason(IrreversibleScan scan) {
        if (StringUtils.hasText(scan.blockingIrreversibleNodeName())) {
            return "路径中已流经不可逆节点 [" + scan.blockingIrreversibleNodeName() + "]，当前无可退回目标";
        }
        return "当前无可退回的历史目标节点（可能受白名单或并行分支策略限制）";
    }

    /**
     * 按完成时间倒序扫描历史已完成 {@code userTask}：
     * <ol>
     *   <li>仅保留位于当前节点严格前置上游（{@code StrictUpstream}）的记录，剔除下游与兄弟并行分支记录；</li>
     *   <li>遇首个不可逆上游节点立即截断，划分可达集与被截断集；</li>
     *   <li>跳过跨并行块内部的不安全节点（防并行汇合后退回分支内部导致 Flowable 永久死锁）。</li>
     * </ol>
     */
    private IrreversibleScan scanReachableHistoryBeforeIrreversible(Task currentTask,
                                                                    BpmnModel model,
                                                                    List<HistoricActivityInstance> finishedHistory) {
        String currentKey = currentTask.getTaskDefinitionKey();
        Set<String> strictUpstream = bpmnModelGetter.collectStrictUpstreamNodeIds(model, currentKey);
        Map<String, BackTargetNodeVO> reachable = new LinkedHashMap<>();
        Set<String> blockedIds = new LinkedHashSet<>();
        String blockingName = null;
        boolean hitIrreversible = false;

        for (HistoricActivityInstance item : finishedHistory) {
            String nodeId = item.getActivityId();
            if (!StringUtils.hasText(nodeId) || nodeId.equals(currentKey)) {
                continue;
            }
            if (!strictUpstream.contains(nodeId)) {
                continue;
            }
            if (hitIrreversible) {
                blockedIds.add(nodeId);
                continue;
            }
            FlowElement el = BpmnModelGetter.findFlowElement(model, nodeId);
            if (el instanceof UserTask ut) {
                ApprovalContext targetCtx = ApprovalContext.from(ut);
                if (targetCtx != null && !targetCtx.isBackTargetAllowed()) {
                    hitIrreversible = true;
                    blockingName = StringUtils.hasText(ut.getName()) ? ut.getName() : nodeId;
                    blockedIds.add(nodeId);
                    continue;
                }
            }
            if (!bpmnModelGetter.isParallelTargetSafe(model, currentKey, nodeId)) {
                continue;
            }
            reachable.putIfAbsent(nodeId, new BackTargetNodeVO(nodeId, item.getActivityName()));
        }
        return new IrreversibleScan(reachable, blockedIds, blockingName);
    }

    private record IrreversibleScan(
            Map<String, BackTargetNodeVO> reachableTargets,
            Set<String> blockedHistoricIds,
            String blockingIrreversibleNodeName
    ) {
    }

    private void assertNotIrreversibleTarget(UserTask targetUserTask) {
        ApprovalContext targetCtx = ApprovalContext.from(targetUserTask);
        if (targetCtx != null && !targetCtx.isBackTargetAllowed()) {
            String targetName = StringUtils.hasText(targetUserTask.getName()) ? targetUserTask.getName() : targetUserTask.getId();
            throw new BaseBusinessException("目标节点 [" + targetName + "] 已设为不可逆节点，禁止退回");
        }
    }

    private void assertParallelBlockSafe(BpmnModel model, String currentNodeId, UserTask targetUserTask) {
        if (!bpmnModelGetter.isParallelTargetSafe(model, currentNodeId, targetUserTask.getId())) {
            String targetName = StringUtils.hasText(targetUserTask.getName()) ? targetUserTask.getName() : targetUserTask.getId();
            throw new BaseBusinessException("目标节点 [" + targetName + "] 位于并行/包容分支内部，禁止从并行汇合后或跨分支退回");
        }
    }

    private List<HistoricActivityInstance> queryFinishedUserTasksDesc(String flowableInstanceId) {
        return requireHistoryService().createHistoricActivityInstanceQuery()
                .processInstanceId(flowableInstanceId)
                .activityType("userTask")
                .finished()
                .orderByHistoricActivityInstanceEndTime().desc()
                .list();
    }

    private List<HistoricActivityInstance> extractFinishedUserTasksDesc(List<HistoricActivityInstance> allActivities) {
        return allActivities.stream()
                .filter(a -> a != null && "userTask".equals(a.getActivityType()) && a.getEndTime() != null)
                .sorted(Comparator.comparing(HistoricActivityInstance::getEndTime, Comparator.reverseOrder()))
                .toList();
    }

    private void assertTargetNodeNotActive(String flowableInstanceId, String targetNodeId) {
        assertTargetNodeNotActive(flowableInstanceId, targetNodeId, null);
    }

    private void assertTargetNodeNotActive(String flowableInstanceId, String targetNodeId, List<Task> activeTasks) {
        if (activeTasks != null) {
            boolean active = activeTasks.stream().anyMatch(t -> targetNodeId.equals(t.getTaskDefinitionKey()));
            if (active) {
                throw new BaseBusinessException("目标节点已有进行中的任务，无法驳回");
            }
            return;
        }
        long activeCount = requireTaskService().createTaskQuery()
                .processInstanceId(flowableInstanceId)
                .taskDefinitionKey(targetNodeId)
                .count();
        if (activeCount > 0) {
            throw new BaseBusinessException("目标节点已有进行中的任务，无法驳回");
        }
    }

    /* ========== 会签 skip_approved 与直返栈维护 ========== */

    private void prepareMultiInstanceBackVariables(Task currentTask,
                                                   ProcessInstanceDO instance,
                                                   UserTask targetUserTask,
                                                   boolean targetMultiInstance,
                                                   BackAssigneePolicyEnum assigneePolicy) {
        if (!targetMultiInstance) {
            return;
        }
        RuntimeService runtimeService = requireRuntimeService();
        String procInstId = currentTask.getProcessInstanceId();
        String targetNodeId = targetUserTask.getId();

        // 清理旧的折算变量与一次性覆写变量
        runtimeService.removeVariable(procInstId, ProcessConstants.VAR_MI_PRE_APPROVED_PREFIX + targetNodeId);
        runtimeService.removeVariable(procInstId, ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + targetNodeId);

        if (assigneePolicy == BackAssigneePolicyEnum.REASSIGN) {
            runtimeService.removeVariable(procInstId, ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + targetNodeId);
        }

        ApprovalContext targetCtx = ApprovalContext.from(targetUserTask);
        if (targetCtx == null || !targetCtx.isCountersign()
                || targetCtx.resolvedBackMultiInstancePolicy() != MultiInstanceBackPolicyEnum.SKIP_APPROVED
                || instance == null || instance.getId() == null || handleInfoMapper == null) {
            return;
        }

        List<String> fullAssignees = resolveFullCountersignAssignees(procInstId, targetNodeId, targetCtx);
        if (fullAssignees.isEmpty()) {
            return;
        }
        Set<String> lastRoundApproved = findLastRoundApprovedUsers(instance.getId(), targetNodeId);
        if (lastRoundApproved.isEmpty()) {
            return;
        }
        List<String> remaining = fullAssignees.stream()
                .filter(u -> !lastRoundApproved.contains(u))
                .toList();
        int preApprovedCount = fullAssignees.size() - remaining.size();
        if (preApprovedCount <= 0 || remaining.isEmpty()) {
            // 全员已通过时自动降级为全员重审，防止任务卡死
            log.info("[会签退回] 节点 {} skip_approved 命中边界兜底(full={}, remaining={})，降级为全员重审",
                    targetNodeId, fullAssignees.size(), remaining.size());
            return;
        }
        // 保留完整名单在 cachedAssignees_，仅把待重审名单放入一次性覆写变量，同时写入已通过人数供 passRate 折算
        runtimeService.setVariable(procInstId, ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + targetNodeId, new ArrayList<>(fullAssignees));
        runtimeService.setVariable(procInstId, ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + targetNodeId, new ArrayList<>(remaining));
        runtimeService.setVariable(procInstId, ProcessConstants.VAR_MI_PRE_APPROVED_PREFIX + targetNodeId, preApprovedCount);
        log.info("[会签退回] 节点 {} 启用 skip_approved: 总人数={}, 已通过免重审={}, 本次待重审={}",
                targetNodeId, fullAssignees.size(), preApprovedCount, remaining.size());
    }

    private List<String> resolveFullCountersignAssignees(String procInstId, String targetNodeId, ApprovalContext targetCtx) {
        RuntimeService runtimeService = requireRuntimeService();
        Object cached = runtimeService.getVariable(procInstId, ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + targetNodeId);
        if (cached instanceof List<?> list && !list.isEmpty()) {
            return list.stream().filter(Objects::nonNull).map(String::valueOf).distinct().toList();
        }
        if (targetCtx.isChoose()) {
            Object chosen = runtimeService.getVariable(procInstId, ProcessConstants.VAR_CHOOSE_PREFIX + targetNodeId);
            if (chosen instanceof List<?> list && !list.isEmpty()) {
                return list.stream().filter(Objects::nonNull).map(String::valueOf).distinct().toList();
            }
        }
        return candidateResolver.resolve(targetCtx, procInstId);
    }

    private Set<String> findLastRoundApprovedUsers(Integer bizInstanceId, String targetNodeId) {
        List<ProcessHandleInfoDO> records = handleInfoMapper.selectList(
                Wrappers.<ProcessHandleInfoDO>lambdaQuery()
                        .eq(ProcessHandleInfoDO::getProcessInstanceId, bizInstanceId)
                        .eq(ProcessHandleInfoDO::getTaskDefinitionKey, targetNodeId)
                        .orderByDesc(ProcessHandleInfoDO::getRound, ProcessHandleInfoDO::getId));
        if (CollectionUtils.isEmpty(records)) {
            return Set.of();
        }
        Integer latestRound = records.get(0).getRound();
        Set<String> approved = new LinkedHashSet<>();
        for (ProcessHandleInfoDO record : records) {
            if (!Objects.equals(latestRound, record.getRound())) {
                break;
            }
            if (HandleTypeEnum.PASS.getCode().equals(record.getHandleType())
                    && StringUtils.hasText(record.getHandleUser())) {
                approved.add(record.getHandleUser());
            }
        }
        return approved;
    }

    private void updateReturnStackOnBack(Task currentTask,
                                         ProcessInstanceDO instance,
                                         ApprovalContext currentCtx,
                                         UserTask targetUserTask,
                                         BackReturnStrategyEnum effectiveStrategy,
                                         String operatorUserId,
                                         String branchScopeId,
                                         boolean collapseOtherBranches) {
        if (stackManager == null) {
            return;
        }
        String procInstId = currentTask.getProcessInstanceId();
        if (effectiveStrategy == BackReturnStrategyEnum.NORMAL) {
            if (collapseOtherBranches) {
                stackManager.clearAll(procInstId);
            } else {
                stackManager.clearBranch(procInstId, branchScopeId);
            }
            return;
        }
        boolean guardEnabled = currentCtx.isBackGatewayGuardEnabled();
        Map<String, List<String>> gatewaySnapshots = guardEnabled && gatewayGuardSupport != null
                ? gatewayGuardSupport.snapshotIntermediateGateways(
                        instance, currentTask.getProcessDefinitionId(), targetUserTask.getId(), currentTask.getTaskDefinitionKey())
                : Map.of();
        String returnAssignee = StringUtils.hasText(operatorUserId) ? operatorUserId : currentTask.getAssignee();
        BackReturnFrame frame = new BackReturnFrame(
                targetUserTask.getId(),
                currentTask.getTaskDefinitionKey(),
                currentTask.getName(),
                returnAssignee,
                guardEnabled,
                gatewaySnapshots,
                branchScopeId);
        stackManager.push(procInstId, frame, collapseOtherBranches);
    }

    /* ========== 执行迁移与办理人分配 ========== */

    private boolean hasParallelActiveBranches(Task currentTask) {
        return hasParallelActiveBranches(currentTask, null);
    }

    private boolean hasParallelActiveBranches(Task currentTask, List<Task> preloadedActiveTasks) {
        List<Task> activeTasks = preloadedActiveTasks != null
                ? preloadedActiveTasks
                : requireTaskService().createTaskQuery()
                        .processInstanceId(currentTask.getProcessInstanceId())
                        .list();
        if (activeTasks.size() <= 1) {
            return false;
        }
        Set<String> movableExecIds = new LinkedHashSet<>();
        for (Task activeTask : activeTasks) {
            movableExecIds.add(resolveMovableExecutionId(activeTask));
        }
        return movableExecIds.size() > 1;
    }

    /**
     * 迁移活跃执行到目标节点（{@code singleBranchOnly=true} 仅迁移当前分支；否则收敛全部活跃分支）
     */
    private void moveExecutionsToTarget(Task currentTask, String targetNodeId, boolean singleBranchOnly) {
        RuntimeService runtimeService = requireRuntimeService();
        String procInstId = currentTask.getProcessInstanceId();

        Set<String> executionIdsToMove = new LinkedHashSet<>();
        if (singleBranchOnly) {
            executionIdsToMove.add(resolveMovableExecutionId(currentTask));
        } else {
            List<Task> activeTasks = requireTaskService().createTaskQuery()
                    .processInstanceId(procInstId)
                    .list();
            if (activeTasks.size() <= 1) {
                executionIdsToMove.add(resolveMovableExecutionId(currentTask));
            } else {
                for (Task activeTask : activeTasks) {
                    executionIdsToMove.add(resolveMovableExecutionId(activeTask));
                }
            }
        }

        if (executionIdsToMove.size() == 1) {
            runtimeService.createChangeActivityStateBuilder()
                    .processInstanceId(procInstId)
                    .moveExecutionToActivityId(executionIdsToMove.iterator().next(), targetNodeId)
                    .changeState();
        } else {
            runtimeService.createChangeActivityStateBuilder()
                    .processInstanceId(procInstId)
                    .moveExecutionsToSingleActivityId(new ArrayList<>(executionIdsToMove), targetNodeId)
                    .changeState();
        }
    }

    public String resolveMovableExecutionId(Task task) {
        if (!flowableFacade.isMultiInstance(task)) {
            return task.getExecutionId();
        }
        Execution child = requireRuntimeService().createExecutionQuery()
                .executionId(task.getExecutionId())
                .singleResult();
        if (child == null || !StringUtils.hasText(child.getParentId())) {
            throw new BaseBusinessException("无法定位多实例父执行: " + task.getId());
        }
        return child.getParentId();
    }

    private void reassignAfterBack(String flowableInstanceId,
                                   UserTask targetUserTask,
                                   boolean targetMultiInstance,
                                   BackAssigneePolicyEnum policy) {
        String targetNodeId = targetUserTask.getId();
        if (targetMultiInstance) {
            List<Task> newTasks = requireTaskService().createTaskQuery()
                    .processInstanceId(flowableInstanceId)
                    .taskDefinitionKey(targetNodeId)
                    .list();
            log.debug("多实例节点 {} 驳回后生成 {} 条任务", targetNodeId, newTasks.size());
            return;
        }
        // 单实例节点：尊重认领(CLAIM)语义，不强行覆盖 assignee
        ApprovalContext targetCtx = ApprovalContext.from(targetUserTask);
        if (targetCtx != null && targetCtx.isClaim()) {
            return;
        }
        Task newTask = requireTaskService().createTaskQuery()
                .processInstanceId(flowableInstanceId)
                .taskDefinitionKey(targetNodeId)
                .singleResult();
        if (newTask == null) {
            return;
        }
        String assignee = resolveSingleAssignee(newTask, targetCtx, policy);
        if (StringUtils.hasText(assignee)) {
            requireTaskService().setAssignee(newTask.getId(), assignee);
        }
    }

    public String resolveSingleAssignee(Task newTask, ApprovalContext targetCtx, BackAssigneePolicyEnum policy) {
        BackAssigneePolicyEnum effective = policy == null ? BackAssigneePolicyEnum.AUTO : policy;
        return switch (effective) {
            case LAST_HANDLER -> findLastHandler(newTask.getProcessInstanceId(), newTask.getTaskDefinitionKey());
            case REASSIGN -> resolveByCandidateConfig(newTask, targetCtx);
            case AUTO -> {
                String last = findLastHandler(newTask.getProcessInstanceId(), newTask.getTaskDefinitionKey());
                yield StringUtils.hasText(last) ? last : resolveByCandidateConfig(newTask, targetCtx);
            }
        };
    }

    public String findLastHandler(String flowableInstanceId, String taskDefinitionKey) {
        return requireHistoryService().createHistoricTaskInstanceQuery()
                .processInstanceId(flowableInstanceId)
                .taskDefinitionKey(taskDefinitionKey)
                .finished()
                .orderByHistoricTaskInstanceEndTime().desc()
                .list().stream()
                .map(HistoricTaskInstance::getAssignee)
                .filter(StringUtils::hasText)
                .findFirst()
                .orElse(null);
    }

    private String resolveByCandidateConfig(Task task, ApprovalContext ctx) {
        if (ctx == null) {
            return null;
        }
        List<String> pool = candidateResolver.resolve(ctx, task.getProcessInstanceId());
        if (CollectionUtils.isEmpty(pool)) {
            return null;
        }
        if (ctx.isChoose()) {
            RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
            Object chosen = runtimeService == null ? null
                    : runtimeService.getVariable(task.getProcessInstanceId(),
                            ProcessConstants.VAR_CHOOSE_PREFIX + task.getTaskDefinitionKey());
            if (chosen instanceof List<?> list) {
                for (Object item : list) {
                    if (item != null && pool.contains(String.valueOf(item))) {
                        return String.valueOf(item);
                    }
                }
            }
        }
        if (ctx.isRandom()) {
            return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        }
        return pool.get(0);
    }

    private BackAssigneePolicyEnum resolvePolicy(String code) {
        BackAssigneePolicyEnum policy = BackAssigneePolicyEnum.of(code);
        return policy == null ? BackAssigneePolicyEnum.AUTO : policy;
    }

    private HistoryService requireHistoryService() {
        HistoryService service = historyServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 历史服务未启用");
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

    private TaskService requireTaskService() {
        TaskService service = taskServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        return service;
    }

}
