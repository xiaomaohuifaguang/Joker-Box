package com.cat.simple.process.engine;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.bpmn.BpmnBuildResult;
import com.cat.simple.process.engine.bpmn.BpmnModelBuilder;
import com.cat.simple.process.engine.bpmn.BpmnModelGetter;
import com.cat.simple.process.engine.bpmn.BpmnValidator;
import com.cat.simple.process.enums.BackAssigneePolicyEnum;
import com.cat.simple.process.model.designer.RawData;
import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import com.cat.simple.process.model.vo.BackConfigVO;
import com.cat.simple.process.model.vo.BackTargetNodeVO;
import com.cat.simple.process.model.vo.NextUserTaskInfoVO;
import com.cat.simple.process.model.vo.ProcessTrackVO;
import lombok.RequiredArgsConstructor;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.HistoryService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricActivityInstance;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Flowable 模型查询、节点预判与运行轨迹统一门面
 */
@Component
@RequiredArgsConstructor
public class FlowableFacade {

    private final ObjectProvider<TaskService> taskServiceProvider;
    private final ObjectProvider<HistoryService> historyServiceProvider;
    private final CandidateResolver candidateResolver;
    private final BpmnModelBuilder bpmnModelBuilder;
    private final BpmnValidator bpmnValidator;
    private final BpmnModelGetter bpmnModelGetter;

    public BpmnBuildResult buildBpmn(String processKey,
                                     String processName,
                                     String processDescription,
                                     RawData rawData,
                                     ProcessDefinitionFormDO globalFormBinding) {
        return bpmnModelBuilder.build(processKey, processName, processDescription, rawData, globalFormBinding);
    }

    public void validateBpmnModel(BpmnModel bpmnModel) {
        bpmnValidator.validate(bpmnModel);
    }

    public BpmnModel validateBpmnXml(String bpmnXml) {
        return bpmnValidator.validateXml(bpmnXml);
    }

    public boolean isMultiInstance(Task task) {
        return task != null && isMultiInstance(task.getProcessDefinitionId(), task.getTaskDefinitionKey());
    }

    public boolean isMultiInstance(String processDefinitionId, String taskDefinitionKey) {
        BpmnModel model = bpmnModelGetter.getBpmnModel(processDefinitionId);
        if (!(model.getFlowElement(taskDefinitionKey) instanceof UserTask ut)) {
            return false;
        }
        return ut.getLoopCharacteristics() != null;
    }

    public ApprovalContext getApprovalContext(String taskId) {
        Task task = requireTaskService().createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new BaseBusinessException("任务不存在: " + taskId);
        }
        return getApprovalContext(task);
    }

    public ApprovalContext getApprovalContext(Task task) {
        BpmnModel bpmnModel = bpmnModelGetter.getBpmnModel(task.getProcessDefinitionId());
        FlowElement element = bpmnModel.getMainProcess().getFlowElement(task.getTaskDefinitionKey());
        if (!(element instanceof UserTask userTask)) {
            return null;
        }
        return ApprovalContext.from(userTask);
    }

    public BackConfigVO getBackConfig(String taskId) {
        return toBackConfig(getApprovalContext(taskId));
    }

    public BackConfigVO toBackConfig(ApprovalContext context) {
        BackConfigVO config = new BackConfigVO();
        if (context == null) {
            return config.setAllowBack(false)
                    .setBackAssigneePolicy(BackAssigneePolicyEnum.AUTO.getCode());
        }
        String backType = context.backType();
        String policy = StringUtils.hasText(context.backAssigneePolicy())
                ? context.backAssigneePolicy()
                : BackAssigneePolicyEnum.AUTO.getCode();
        return config.setAllowBack(StringUtils.hasText(backType))
                .setBackType(backType)
                .setBackNodeId(context.backNodeId())
                .setBackAssigneePolicy(policy);
    }

    /**
     * 获取当前任务可回退的历史用户任务节点列表（按最近结束时间倒序去重，排除当前节点自身）
     */
    public List<BackTargetNodeVO> getAvailableBackTargets(String taskId) {
        Task task = requireTaskService().createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new BaseBusinessException("任务不存在: " + taskId);
        }
        List<HistoricActivityInstance> history = requireHistoryService()
                .createHistoricActivityInstanceQuery()
                .processInstanceId(task.getProcessInstanceId())
                .activityType("userTask")
                .orderByHistoricActivityInstanceEndTime().desc()
                .list();

        Map<String, BackTargetNodeVO> targets = new LinkedHashMap<>();
        for (HistoricActivityInstance item : history) {
            String nodeId = item.getActivityId();
            if (!StringUtils.hasText(nodeId) || nodeId.equals(task.getTaskDefinitionKey())) {
                continue;
            }
            targets.putIfAbsent(nodeId, new BackTargetNodeVO(nodeId, item.getActivityName()));
        }
        return new ArrayList<>(targets.values());
    }

    public StartEvent getStartEvent(String processKey, String version) {
        BpmnModel bpmnModel = bpmnModelGetter.getBpmnModel(processKey, version);
        Process process = bpmnModel.getMainProcess();
        if (process == null) {
            throw new BaseBusinessException("流程模型缺少主流程定义");
        }
        FlowElement initial = process.getInitialFlowElement();
        if (initial instanceof StartEvent startEvent) {
            return startEvent;
        }
        for (FlowElement element : process.getFlowElements()) {
            if (element instanceof StartEvent startEvent) {
                return startEvent;
            }
        }
        throw new BaseBusinessException("流程定义中未找到开始事件(StartEvent)");
    }

    public List<NextUserTaskInfoVO> findStartNextUserTaskInfos(String processKey, String version) {
        return toNextUserTaskInfos(findStartNextUserTasks(processKey, version));
    }

    public List<NextUserTaskInfoVO> findNextUserTaskInfos(String processKey, String version, String currentNodeId) {
        return toNextUserTaskInfos(findNextUserTasks(processKey, version, currentNodeId));
    }

    /**
     * 查找流程发起后的下一跳用户任务（若首节点为自动通过的 {@code applyNode}，则继续向下穿透一级）
     */
    public List<UserTask> findStartNextUserTasks(String processKey, String version) {
        StartEvent startEvent = getStartEvent(processKey, version);
        List<UserTask> nextTasks = findNextUserTasks(processKey, version, startEvent.getId());
        if (nextTasks.size() == 1 && ProcessConstants.SPECIAL_NODE_APPLY.equals(nextTasks.get(0).getId())) {
            nextTasks = findNextUserTasks(processKey, version, nextTasks.get(0).getId());
        }
        return nextTasks;
    }

    /**
     * 沿出线跳过网关、服务任务等非人工节点，收集可达的下一跳 {@link UserTask}
     */
    public List<UserTask> findNextUserTasks(String processKey, String version, String currentNodeId) {
        BpmnModel bpmnModel = bpmnModelGetter.getBpmnModel(processKey, version);
        Process mainProcess = bpmnModel.getMainProcess();
        FlowElement current = mainProcess.getFlowElement(currentNodeId);
        if (!(current instanceof FlowNode currentNode)) {
            throw new BaseBusinessException("流程节点不存在或非流转节点: " + currentNodeId);
        }
        List<UserTask> result = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        for (SequenceFlow sf : currentNode.getOutgoingFlows()) {
            collectNextUserTasks(mainProcess, sf.getTargetRef(), result, visited);
        }
        return result;
    }

    public List<NextUserTaskInfoVO> toNextUserTaskInfos(List<UserTask> userTasks) {
        if (CollectionUtils.isEmpty(userTasks)) {
            return List.of();
        }
        List<NextUserTaskInfoVO> infos = new ArrayList<>(userTasks.size());
        for (UserTask userTask : userTasks) {
            ApprovalContext ctx = ApprovalContext.from(userTask);
            if (ctx == null) {
                continue;
            }
            NextUserTaskInfoVO info = new NextUserTaskInfoVO(ctx.type().getCode(), userTask.getId(), userTask.getName());
            if (ctx.type().isChoose()) {
                info.setCandidateUsers(candidateResolver.listCandidateUsersWithoutApplicant(ctx));
            }
            infos.add(info);
        }
        return infos;
    }

    /**
     * 组装流程运行轨迹（已完成节点、活动节点、已走过连线）
     */
    public ProcessTrackVO getProcessTrack(String flowableProcessInstanceId) {
        ProcessTrackVO track = new ProcessTrackVO();
        if (!StringUtils.hasText(flowableProcessInstanceId)) {
            return track;
        }
        List<HistoricActivityInstance> activities = requireHistoryService()
                .createHistoricActivityInstanceQuery()
                .processInstanceId(flowableProcessInstanceId)
                .orderByHistoricActivityInstanceStartTime().asc()
                .list();

        Set<String> done = new LinkedHashSet<>();
        Set<String> active = new LinkedHashSet<>();
        Set<String> edges = new LinkedHashSet<>();

        for (HistoricActivityInstance act : activities) {
            if ("sequenceFlow".equals(act.getActivityType())) {
                edges.add(act.getActivityId());
                continue;
            }
            if (act.getEndTime() == null) {
                active.add(act.getActivityId());
            } else {
                done.add(act.getActivityId());
            }
        }
        return track.setDoneNodeIds(new ArrayList<>(done))
                .setActiveNodeIds(new ArrayList<>(active))
                .setPassedEdgeIds(new ArrayList<>(edges));
    }

    private void collectNextUserTasks(Process process, String elementId, List<UserTask> result, Set<String> visited) {
        if (!StringUtils.hasText(elementId) || !visited.add(elementId)) {
            return;
        }
        FlowElement element = process.getFlowElement(elementId);
        if (element == null) {
            return;
        }
        if (element instanceof UserTask userTask) {
            result.add(userTask);
            return;
        }
        if (element instanceof FlowNode flowNode) {
            for (SequenceFlow sf : flowNode.getOutgoingFlows()) {
                collectNextUserTasks(process, sf.getTargetRef(), result, visited);
            }
        }
    }

    private TaskService requireTaskService() {
        TaskService service = taskServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        return service;
    }

    private HistoryService requireHistoryService() {
        HistoryService service = historyServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 历史服务未启用");
        }
        return service;
    }

}
