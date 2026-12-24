package com.cat.simple.process.engine.bpmn;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.engine.approval.ApprovalContext;
import lombok.RequiredArgsConstructor;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.ExclusiveGateway;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.InclusiveGateway;
import org.flowable.bpmn.model.ParallelGateway;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.repository.ProcessDefinition;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Flowable {@link BpmnModel} 统一查询与拓扑分析封装
 */
@Component
@RequiredArgsConstructor
public class BpmnModelGetter {

    private final ObjectProvider<RepositoryService> repositoryServiceProvider;

    /**
     * 并行/包容分支作用域（当节点处于某个并行/包容分叉网关分支内时返回）
     *
     * @param branchEntryFlowId 分叉网关进入当前分支的首条连线 ID（用作并行直返栈分支隔离键）
     * @param branchNodeIds     当前分支内位于分叉网关之后、当前节点及上游的节点 ID 集合
     */
    public record ParallelBranchScope(String branchEntryFlowId, Set<String> branchNodeIds) {
    }

    public BpmnModel getBpmnModel(String processDefinitionId) {
        BpmnModel model = requireRepositoryService().getBpmnModel(processDefinitionId);
        if (model == null) {
            throw new BaseBusinessException("流程模型不存在: " + processDefinitionId);
        }
        return model;
    }

    public BpmnModel getBpmnModel(String processKey, String version) {
        return getBpmnModel(processKey, parseVersion(version));
    }

    public BpmnModel getBpmnModel(String processKey, int version) {
        ProcessDefinition definition = requireRepositoryService().createProcessDefinitionQuery()
                .processDefinitionKey(processKey)
                .processDefinitionVersion(version)
                .singleResult();
        if (definition == null) {
            throw new BaseBusinessException("Flowable 流程定义不存在: key=" + processKey + ", version=" + version);
        }
        return getBpmnModel(definition.getId());
    }

    /**
     * 按流程 Key 与版本号查询 Flowable {@link ProcessDefinition}
     */
    public ProcessDefinition getDeployedDefinition(String processKey, String version) {
        ProcessDefinition definition = requireRepositoryService().createProcessDefinitionQuery()
                .processDefinitionKey(processKey)
                .processDefinitionVersion(parseVersion(version))
                .singleResult();
        if (definition == null) {
            throw new BaseBusinessException("Flowable 流程定义不存在: key=" + processKey + ", version=" + version);
        }
        return definition;
    }

    /**
     * 计算严格前置上游节点集（不含自身）：
     * {@code ForwardReachable(startEvent, stopAt=currentNodeId) ∩ BackwardReachable(currentNodeId)}。
     * <ul>
     *   <li>彻底排除多轮驳回历史中的下游节点与并行兄弟分支节点；</li>
     *   <li>带环图（如 {@code Start -> A -> B -> C -> GW -> A}）中不沿回边误将下游节点纳入上游。</li>
     * </ul>
     */
    public Set<String> collectStrictUpstreamNodeIds(BpmnModel model, String currentNodeId) {
        return resolveStrictUpstreamNodeIds(model, currentNodeId, false);
    }

    /**
     * 静态计算严格前置上游节点集（不含不可逆截断，供校验器区分“非上游”与“必经不可逆节点”）
     */
    public static Set<String> resolveStrictUpstreamNodeIds(BpmnModel model, String currentNodeId) {
        return resolveStrictUpstreamNodeIds(model, currentNodeId, false);
    }

    /**
     * 静态计算严格前置上游 {@link UserTask}（反向遍历遇到不可逆节点 {@code backTargetAllowed=false} 时剪枝停止扩散），
     * 与前端设计器候选过滤与发布强校验 100% 同源
     */
    public static Set<String> collectStrictUpstreamUserTasksWithoutIrreversible(BpmnModel model, String currentNodeId) {
        Set<String> ids = resolveStrictUpstreamNodeIds(model, currentNodeId, true);
        Set<String> userTasks = new LinkedHashSet<>();
        for (String id : ids) {
            if (findElementStatic(model, id) instanceof UserTask) {
                userTasks.add(id);
            }
        }
        return userTasks;
    }

    /**
     * 查找当前节点所处的最近一层并行/包容分叉分支作用域（成对深度计数，支持连续/嵌套并行块）；
     * 若不在任何并行/包容分支内则返回 {@code null}
     */
    public ParallelBranchScope findParallelBranchScope(BpmnModel model, String currentNodeId) {
        return resolveParallelBranchScope(model, currentNodeId);
    }

    /**
     * 判定从 {@code currentNodeId} 退回至 {@code targetNodeId} 是否满足并行块边界安全（防 Flowable 并行汇合永久死锁）：
     * 若目标位于某并行/包容分支内，仅当当前节点处于同一分支内才允许退回
     */
    public boolean isParallelTargetSafe(BpmnModel model, String currentNodeId, String targetNodeId) {
        return checkParallelTargetSafe(model, currentNodeId, targetNodeId);
    }

    public static boolean checkParallelTargetSafe(BpmnModel model, String currentNodeId, String targetNodeId) {
        ParallelBranchScope targetScope = resolveParallelBranchScope(model, targetNodeId);
        if (targetScope == null) {
            return true;
        }
        ParallelBranchScope currentScope = resolveParallelBranchScope(model, currentNodeId);
        return currentScope != null && targetScope.branchEntryFlowId().equals(currentScope.branchEntryFlowId());
    }

    public static ParallelBranchScope resolveParallelBranchScope(BpmnModel model, String currentNodeId) {
        if (model == null || !StringUtils.hasText(currentNodeId)) {
            return null;
        }
        FlowElement start = findElementStatic(model, currentNodeId);
        if (!(start instanceof FlowNode)) {
            return null;
        }

        Set<String> branchNodes = new LinkedHashSet<>();
        String entryFlowId = null;

        record Step(String nodeId, int joinDepth) {
        }
        Deque<Step> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.offer(new Step(currentNodeId, 0));
        visited.add(currentNodeId + "#0");

        while (!queue.isEmpty()) {
            Step step = queue.poll();
            FlowElement el = findElementStatic(model, step.nodeId());
            if (!(el instanceof FlowNode node)) {
                continue;
            }
            if (step.joinDepth() == 0) {
                branchNodes.add(node.getId());
            }
            for (SequenceFlow incoming : node.getIncomingFlows()) {
                if (incoming == null || !StringUtils.hasText(incoming.getSourceRef())) {
                    continue;
                }
                FlowElement srcEl = findElementStatic(model, incoming.getSourceRef());
                if (!(srcEl instanceof FlowNode srcNode)) {
                    continue;
                }
                boolean isParallelOrInclusive = srcNode instanceof ParallelGateway || srcNode instanceof InclusiveGateway;
                boolean isFork = isParallelOrInclusive && srcNode.getOutgoingFlows().size() >= 2;
                boolean isJoin = isParallelOrInclusive && srcNode.getIncomingFlows().size() >= 2
                        && srcNode.getOutgoingFlows().size() < 2;

                if (isFork && step.joinDepth() == 0) {
                    if (entryFlowId == null) {
                        entryFlowId = incoming.getId();
                    }
                    continue;
                }
                int nextDepth = step.joinDepth();
                if (isJoin) {
                    nextDepth++;
                } else if (isFork && nextDepth > 0) {
                    nextDepth--;
                }
                String key = srcNode.getId() + "#" + nextDepth;
                if (visited.add(key)) {
                    queue.offer(new Step(srcNode.getId(), nextDepth));
                }
            }
        }
        return entryFlowId == null ? null : new ParallelBranchScope(entryFlowId, branchNodes);
    }

    /**
     * 查找 {@code fromNodeId -> toNodeId} 中间路径上的全部分叉排他/包容网关（出线 {@code >= 2}）
     */
    public List<FlowNode> findIntermediateBranchingGateways(BpmnModel model, String fromNodeId, String toNodeId) {
        if (model == null || !StringUtils.hasText(fromNodeId) || !StringUtils.hasText(toNodeId)) {
            return List.of();
        }
        Set<String> forward = collectForwardReachable(model, fromNodeId, toNodeId);
        if (!forward.contains(toNodeId)) {
            return List.of();
        }
        Set<String> backward = collectBackwardReachable(model, toNodeId, fromNodeId, false);
        List<FlowNode> gateways = new ArrayList<>();
        for (String id : forward) {
            if (id.equals(fromNodeId) || id.equals(toNodeId) || !backward.contains(id)) {
                continue;
            }
            FlowElement el = findElementStatic(model, id);
            if ((el instanceof ExclusiveGateway || el instanceof InclusiveGateway)
                    && ((FlowNode) el).getOutgoingFlows().size() >= 2) {
                gateways.add((FlowNode) el);
            }
        }
        return gateways;
    }

    private static Set<String> resolveStrictUpstreamNodeIds(BpmnModel model,
                                                            String currentNodeId,
                                                            boolean stopAtIrreversible) {
        if (model == null || !StringUtils.hasText(currentNodeId)) {
            return Set.of();
        }
        Set<String> backward = collectBackwardReachable(model, currentNodeId, null, stopAtIrreversible);
        backward.remove(currentNodeId);
        if (backward.isEmpty()) {
            return Set.of();
        }
        StartEvent startEvent = findStartEventStatic(model);
        if (startEvent == null) {
            return backward;
        }
        Set<String> forwardBeforeCurrent = collectForwardReachable(model, startEvent.getId(), currentNodeId);
        forwardBeforeCurrent.remove(currentNodeId);

        Set<String> result = new LinkedHashSet<>();
        for (String id : backward) {
            if (forwardBeforeCurrent.contains(id)) {
                result.add(id);
            }
        }
        return result;
    }

    private static StartEvent findStartEventStatic(BpmnModel model) {
        Process mainProcess = model.getMainProcess();
        if (mainProcess == null) {
            return null;
        }
        if (mainProcess.getInitialFlowElement() instanceof StartEvent se) {
            return se;
        }
        for (FlowElement el : mainProcess.getFlowElements()) {
            if (el instanceof StartEvent se) {
                return se;
            }
        }
        return null;
    }

    private static Set<String> collectForwardReachable(BpmnModel model, String startId, String stopId) {
        Set<String> visited = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        visited.add(startId);
        queue.offer(startId);
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            if (cur.equals(stopId)) {
                continue;
            }
            FlowElement el = findElementStatic(model, cur);
            if (!(el instanceof FlowNode node)) {
                continue;
            }
            for (SequenceFlow sf : node.getOutgoingFlows()) {
                if (sf != null && StringUtils.hasText(sf.getTargetRef()) && visited.add(sf.getTargetRef())) {
                    queue.offer(sf.getTargetRef());
                }
            }
        }
        return visited;
    }

    private static Set<String> collectBackwardReachable(BpmnModel model,
                                                        String endId,
                                                        String stopId,
                                                        boolean stopAtIrreversible) {
        Set<String> visited = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        visited.add(endId);
        queue.offer(endId);
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            if (cur.equals(stopId)) {
                continue;
            }
            FlowElement el = findElementStatic(model, cur);
            if (!(el instanceof FlowNode node)) {
                continue;
            }
            for (SequenceFlow sf : node.getIncomingFlows()) {
                if (sf == null || !StringUtils.hasText(sf.getSourceRef())) {
                    continue;
                }
                String srcId = sf.getSourceRef();
                if (stopAtIrreversible && !srcId.equals(endId) && isIrreversibleUserTask(model, srcId)) {
                    continue;
                }
                if (visited.add(srcId)) {
                    queue.offer(srcId);
                }
            }
        }
        return visited;
    }

    private static boolean isIrreversibleUserTask(BpmnModel model, String nodeId) {
        FlowElement el = findElementStatic(model, nodeId);
        if (!(el instanceof UserTask ut)) {
            return false;
        }
        ApprovalContext ctx = ApprovalContext.from(ut);
        return ctx != null && !ctx.isBackTargetAllowed();
    }

    public static FlowElement findFlowElement(BpmnModel model, String elementId) {
        return findElementStatic(model, elementId);
    }

    private static FlowElement findElementStatic(BpmnModel model, String elementId) {
        if (model.getMainProcess() != null) {
            FlowElement el = model.getMainProcess().getFlowElement(elementId);
            if (el != null) {
                return el;
            }
        }
        return model.getFlowElement(elementId);
    }

    private int parseVersion(String version) {
        try {
            return Integer.parseInt(version);
        } catch (NumberFormatException e) {
            throw new BaseBusinessException("非法流程版本号: " + version);
        }
    }

    private RepositoryService requireRepositoryService() {
        RepositoryService service = repositoryServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 流程引擎未启用");
        }
        return service;
    }

}
