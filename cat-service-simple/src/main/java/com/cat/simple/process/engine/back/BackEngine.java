package com.cat.simple.process.engine.back;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.bpmn.BpmnModelGetter;
import com.cat.simple.process.enums.ApprovalTypeEnum;
import com.cat.simple.process.enums.BackAssigneePolicyEnum;
import com.cat.simple.process.enums.BackTypeEnum;
import com.cat.simple.process.model.vo.BackConfigVO;
import lombok.RequiredArgsConstructor;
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
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 流程任务驳回/退回核心引擎
 * <p>
 * 支持 {@code PREV / SPECIFIC / CHOOSE} 三种目标选择模式、多实例与并行分支收敛退回，
 * 以及 {@code AUTO / LAST_HANDLER / REASSIGN} 退回后办理人策略（尊重 {@code CLAIM} 认领与 {@code RANDOM} 随机语义）。
 * </p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BackEngine {

    private final FlowableFacade flowableFacade;
    private final BpmnModelGetter bpmnModelGetter;
    private final CandidateResolver candidateResolver;
    private final ObjectProvider<HistoryService> historyServiceProvider;
    private final ObjectProvider<RuntimeService> runtimeServiceProvider;
    private final ObjectProvider<TaskService> taskServiceProvider;

    /**
     * 执行任务驳回并返回解析后的目标节点信息（不修改入参 DTO）
     */
    public BackResult back(Task task, String requestedTargetNodeId) {
        BackConfigVO config = flowableFacade.toBackConfig(flowableFacade.getApprovalContext(task));
        if (!config.isAllowBack()) {
            throw new BaseBusinessException("当前节点未开启驳回功能");
        }
        BackTypeEnum backType = BackTypeEnum.of(config.getBackType());
        if (backType == null) {
            throw new BaseBusinessException("不支持的驳回方式: " + config.getBackType());
        }

        UserTask targetUserTask = resolveTargetUserTask(task, config, backType, requestedTargetNodeId);
        String targetNodeId = targetUserTask.getId();
        assertTargetNodeNotActive(task.getProcessInstanceId(), targetNodeId);

        BackAssigneePolicyEnum policy = resolvePolicy(config.getBackAssigneePolicy());
        boolean targetMultiInstance = flowableFacade.isMultiInstance(task.getProcessDefinitionId(), targetNodeId);
        if (targetMultiInstance && policy == BackAssigneePolicyEnum.REASSIGN) {
            requireRuntimeService().removeVariable(
                    task.getProcessInstanceId(), ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + targetNodeId);
        }

        moveExecutionsToTarget(task, targetNodeId);
        reassignAfterBack(task.getProcessInstanceId(), targetUserTask, targetMultiInstance, policy);

        return new BackResult(targetNodeId, targetUserTask.getName());
    }

    private UserTask resolveTargetUserTask(Task task,
                                           BackConfigVO config,
                                           BackTypeEnum backType,
                                           String requestedTargetNodeId) {
        String targetNodeId = switch (backType) {
            case PREV -> resolvePreviousNodeId(task);
            case SPECIFIC -> {
                if (!StringUtils.hasText(config.getBackNodeId())) {
                    throw new BaseBusinessException("当前节点未配置固定驳回目标节点");
                }
                yield config.getBackNodeId();
            }
            case CHOOSE -> {
                if (!StringUtils.hasText(requestedTargetNodeId)) {
                    throw new BaseBusinessException("请选择驳回目标节点");
                }
                assertHistoricUserTaskExists(task.getProcessInstanceId(), requestedTargetNodeId);
                yield requestedTargetNodeId;
            }
        };
        BpmnModel model = bpmnModelGetter.getBpmnModel(task.getProcessDefinitionId());
        FlowElement element = model.getFlowElement(targetNodeId);
        if (!(element instanceof UserTask userTask)) {
            throw new BaseBusinessException("驳回目标节点不存在或非用户任务: " + targetNodeId);
        }
        return userTask;
    }

    private String resolvePreviousNodeId(Task task) {
        return requireHistoryService().createHistoricActivityInstanceQuery()
                .processInstanceId(task.getProcessInstanceId())
                .activityType("userTask")
                .finishedBefore(task.getCreateTime())
                .orderByHistoricActivityInstanceEndTime().desc()
                .list().stream()
                .filter(h -> StringUtils.hasText(h.getActivityId())
                        && !h.getActivityId().equals(task.getTaskDefinitionKey()))
                .findFirst()
                .map(HistoricActivityInstance::getActivityId)
                .orElseThrow(() -> new BaseBusinessException("没有可驳回的上级节点"));
    }

    private void assertHistoricUserTaskExists(String flowableInstanceId, String targetNodeId) {
        long count = requireHistoryService().createHistoricActivityInstanceQuery()
                .processInstanceId(flowableInstanceId)
                .activityId(targetNodeId)
                .activityType("userTask")
                .count();
        if (count == 0) {
            throw new BaseBusinessException("无效的回退目标节点（历史未经过）: " + targetNodeId);
        }
    }

    private void assertTargetNodeNotActive(String flowableInstanceId, String targetNodeId) {
        long activeCount = requireTaskService().createTaskQuery()
                .processInstanceId(flowableInstanceId)
                .taskDefinitionKey(targetNodeId)
                .count();
        if (activeCount > 0) {
            throw new BaseBusinessException("目标节点已有进行中的任务，无法驳回");
        }
    }

    /**
     * 迁移活跃执行到目标节点（兼容单实例、多实例与并行分支收敛退回，避免残留孤立分支任务）
     */
    private void moveExecutionsToTarget(Task currentTask, String targetNodeId) {
        RuntimeService runtimeService = requireRuntimeService();
        String procInstId = currentTask.getProcessInstanceId();

        List<Task> activeTasks = requireTaskService().createTaskQuery()
                .processInstanceId(procInstId)
                .list();

        Set<String> executionIdsToMove = new LinkedHashSet<>();
        if (activeTasks.size() <= 1) {
            executionIdsToMove.add(resolveMovableExecutionId(currentTask));
        } else {
            for (Task activeTask : activeTasks) {
                executionIdsToMove.add(resolveMovableExecutionId(activeTask));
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

    private String resolveMovableExecutionId(Task task) {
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
        if (targetCtx != null && targetCtx.type() == ApprovalTypeEnum.CLAIM) {
            return;
        }
        Task newTask = requireTaskService().createTaskQuery()
                .processInstanceId(flowableInstanceId)
                .taskDefinitionKey(targetNodeId)
                .singleResult();
        if (newTask == null) {
            // 可能已被 autoApproveIfSelf 等后置逻辑自动流转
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
        if (ctx.type() == ApprovalTypeEnum.RANDOM) {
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
