package com.cat.simple.process.engine.back;

import com.cat.simple.process.engine.bpmn.BpmnModelGetter;
import com.cat.simple.process.engine.gateway.GatewayConditionEngine;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.ExclusiveGateway;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.InclusiveGateway;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.common.engine.api.delegate.Expression;
import org.flowable.common.engine.impl.variable.MapDelegateVariableContainer;
import org.flowable.engine.ProcessEngineConfiguration;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 直返网关防绕过支持：在驳回时快照中间排他/包容分叉网关命中的出口连线，重提时重新求值比对是否路由变更
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BackGatewayGuardSupport {

    private final BpmnModelGetter bpmnModelGetter;
    private final GatewayConditionEngine gatewayConditionEngine;
    private final ObjectProvider<RuntimeService> runtimeServiceProvider;
    private final ObjectProvider<ProcessEngineConfiguration> engineConfigProvider;

    /**
     * 快照 {@code targetNodeId -> returnToNodeId} 路径上所有分叉排他/包容网关当前命中的出口连线 ID 列表
     */
    public Map<String, List<String>> snapshotIntermediateGateways(ProcessInstanceDO instance,
                                                                  String processDefinitionId,
                                                                  String targetNodeId,
                                                                  String returnToNodeId) {
        if (instance == null || !StringUtils.hasText(processDefinitionId)) {
            return Map.of();
        }
        BpmnModel model = bpmnModelGetter.getBpmnModel(processDefinitionId);
        List<FlowNode> gateways = bpmnModelGetter.findIntermediateBranchingGateways(model, targetNodeId, returnToNodeId);
        if (gateways.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> processVars = loadProcessVariables(instance.getProcessInstanceId());
        Map<String, List<String>> snapshot = new LinkedHashMap<>();
        for (FlowNode gateway : gateways) {
            snapshot.put(gateway.getId(), evaluateMatchedOutgoingFlows(instance, gateway, processVars));
        }
        return snapshot;
    }

    /**
     * 校验快照中所有中间网关在最新表单/变量下的命中出口是否发生变化；有任意变化则返回 {@code true}（触发降级重走）
     */
    public boolean hasGatewayRouteChanged(ProcessInstanceDO instance,
                                          String processDefinitionId,
                                          Map<String, List<String>> snapshots) {
        if (CollectionUtils.isEmpty(snapshots) || instance == null || !StringUtils.hasText(processDefinitionId)) {
            return false;
        }
        BpmnModel model = bpmnModelGetter.getBpmnModel(processDefinitionId);
        Map<String, Object> processVars = loadProcessVariables(instance.getProcessInstanceId());
        for (Map.Entry<String, List<String>> entry : snapshots.entrySet()) {
            FlowElement element = BpmnModelGetter.findFlowElement(model, entry.getKey());
            if (!(element instanceof FlowNode gateway)) {
                continue;
            }
            List<String> currentMatched = evaluateMatchedOutgoingFlows(instance, gateway, processVars);
            List<String> snapshotMatched = entry.getValue() == null ? List.of() : entry.getValue();
            if (!Objects.equals(snapshotMatched, currentMatched)) {
                log.info("[网关防绕过] 检测到中间网关 [{}] 路由变化: snapshot={} -> current={}, 触发降级重走",
                        entry.getKey(), snapshotMatched, currentMatched);
                return true;
            }
        }
        return false;
    }

    private List<String> evaluateMatchedOutgoingFlows(ProcessInstanceDO instance,
                                                      FlowNode gateway,
                                                      Map<String, Object> processVars) {
        boolean isExclusive = gateway instanceof ExclusiveGateway;
        String defaultFlowId = isExclusive
                ? ((ExclusiveGateway) gateway).getDefaultFlow()
                : (gateway instanceof InclusiveGateway ig ? ig.getDefaultFlow() : null);

        List<String> matched = new ArrayList<>();
        for (SequenceFlow flow : gateway.getOutgoingFlows()) {
            if (flow == null || !StringUtils.hasText(flow.getId())) {
                continue;
            }
            if (flow.getId().equals(defaultFlowId)) {
                continue;
            }
            if (evaluateSequenceFlow(instance, flow, processVars)) {
                matched.add(flow.getId());
                if (isExclusive) {
                    return matched;
                }
            }
        }
        if (matched.isEmpty() && StringUtils.hasText(defaultFlowId)) {
            return List.of(defaultFlowId);
        }
        Collections.sort(matched);
        return matched;
    }

    private boolean evaluateSequenceFlow(ProcessInstanceDO instance,
                                         SequenceFlow flow,
                                         Map<String, Object> processVars) {
        String expr = flow.getConditionExpression();
        if (!StringUtils.hasText(expr)) {
            return true;
        }
        if (expr.contains("gatewayConditionEvaluator.evaluate")) {
            return gatewayConditionEngine.evaluate(
                    instance.getProcessDefinitionId(),
                    instance.getProcessDefinitionVersion(),
                    flow.getId(),
                    instance.getId(),
                    processVars);
        }
        return evaluateNativeExpression(expr, processVars);
    }

    private boolean evaluateNativeExpression(String expr, Map<String, Object> processVars) {
        ProcessEngineConfiguration cfg = engineConfigProvider.getIfAvailable();
        if (!(cfg instanceof ProcessEngineConfigurationImpl impl) || impl.getExpressionManager() == null) {
            return false;
        }
        try {
            Expression expression = impl.getExpressionManager().createExpression(expr);
            Object val = expression.getValue(new MapDelegateVariableContainer(processVars, null));
            return Boolean.TRUE.equals(val);
        } catch (Exception e) {
            log.debug("评估原生网关表达式失败（按 false 处理）: expr={}, err={}", expr, e.getMessage());
            return false;
        }
    }

    private Map<String, Object> loadProcessVariables(String flowableInstanceId) {
        RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
        if (runtimeService == null || !StringUtils.hasText(flowableInstanceId)) {
            return Collections.emptyMap();
        }
        Map<String, Object> vars = runtimeService.getVariables(flowableInstanceId);
        return vars == null ? Collections.emptyMap() : vars;
    }

}
