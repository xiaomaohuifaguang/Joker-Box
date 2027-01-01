package com.cat.simple.process.engine.bpmn;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.enums.BackAssigneePolicyEnum;
import com.cat.simple.process.mapper.handler.ProcessJsonCodec;
import com.cat.simple.process.model.designer.DesignerEdge;
import com.cat.simple.process.model.designer.DesignerNode;
import com.cat.simple.process.model.designer.RawData;
import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import com.cat.simple.process.model.entity.ProcessNodeFieldPermissionDO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionNodeVO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionVO;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.converter.BpmnXMLConverter;
import org.flowable.bpmn.model.BaseElement;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.EndEvent;
import org.flowable.bpmn.model.ExclusiveGateway;
import org.flowable.bpmn.model.ExtensionAttribute;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.InclusiveGateway;
import org.flowable.bpmn.model.ParallelGateway;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.ServiceTask;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static com.cat.simple.process.enums.ExtensionElementEnum.*;

/**
 * 流程设计器画布数据 {@link RawData} → Flowable {@link BpmnModel} 构建器（纯 Jackson，零 Fastjson）
 */
@Slf4j
@Component
public class BpmnModelBuilder {

    /**
     * 将画布数据编译为 Flowable {@link BpmnModel}、XML 字符串以及派生配置（网关条件、节点表单绑定、节点字段权限）
     *
     * @param processKey         流程定义 Key
     * @param processName        流程定义名称
     * @param processDescription 流程描述
     * @param rawData            前端画布数据
     * @param globalFormBinding  全局表单绑定（可为 {@code null}）
     * @return 构建产物
     */
    public BpmnBuildResult build(String processKey,
                                 String processName,
                                 String processDescription,
                                 RawData rawData,
                                 ProcessDefinitionFormDO globalFormBinding) {
        if (rawData == null) {
            throw new BaseBusinessException("流程画布数据不能为空");
        }
        BpmnModel bpmnModel = new BpmnModel();
        Process process = new Process();
        process.setId(processKey);
        process.setName(processName);
        process.setDocumentation(processDescription);
        process.setExecutable(true);

        Set<String> exclusiveGatewayIds = new HashSet<>();
        Set<String> inclusiveGatewayIds = new HashSet<>();
        List<ProcessGatewayConditionVO> gatewayConditions = new ArrayList<>();
        List<ProcessDefinitionFormDO> nodeFormBindings = new ArrayList<>();
        List<ProcessNodeFieldPermissionDO> nodeFieldPermissions = new ArrayList<>();

        List<DesignerNode> nodes = rawData.getNodes();
        if (!CollectionUtils.isEmpty(nodes)) {
            for (DesignerNode node : nodes) {
                if (node == null || !StringUtils.hasText(node.getType())) {
                    continue;
                }
                Map<String, Object> data = node.getData() == null ? Collections.emptyMap() : node.getData();
                switch (node.getType()) {
                    case "startEvent" -> {
                        StartEvent startEvent = new StartEvent();
                        startEvent.setId(node.getId());
                        startEvent.setName(asString(data.get("label")));
                        startEvent.setDocumentation(asString(data.get("description")));
                        setStartEventExtensionElements(startEvent, data);
                        process.addFlowElement(startEvent);
                        collectNodeFormAndPermissions(node.getId(), globalFormBinding, data, nodeFormBindings, nodeFieldPermissions);
                    }
                    case "userTask" -> {
                        UserTask userTask = new UserTask();
                        userTask.setId(node.getId());
                        userTask.setName(asString(data.get("label")));
                        userTask.setDocumentation(asString(data.get("description")));
                        setUserTaskExtensionElements(userTask, data);
                        process.addFlowElement(userTask);
                        collectNodeFormAndPermissions(node.getId(), globalFormBinding, data, nodeFormBindings, nodeFieldPermissions);
                    }
                    case "serviceTask" -> {
                        ServiceTask serviceTask = new ServiceTask();
                        serviceTask.setId(node.getId());
                        serviceTask.setName(asString(data.get("label")));
                        serviceTask.setDocumentation(asString(data.get("description")));
                        setServiceTaskExtensionElements(serviceTask, data);
                        process.addFlowElement(serviceTask);
                    }
                    case "ccNode" -> {
                        ServiceTask ccTask = new ServiceTask();
                        ccTask.setId(node.getId());
                        ccTask.setName(asString(data.get("label")));
                        ccTask.setDocumentation(asString(data.get("description")));
                        ccTask.setImplementationType(ProcessConstants.SERVICE_TASK_DELEGATE_EXPRESSION);
                        ccTask.setImplementation("${" + ProcessConstants.DELEGATE_PROCESS_CC + "}");
                        addExtensionIfPresent(ccTask, CC_USERS.getCode(), asCsvString(data.get(CC_USERS.getCode())), CC_USERS.getDescription());
                        addExtensionIfPresent(ccTask, CC_ROLES.getCode(), asCsvString(data.get(CC_ROLES.getCode())), CC_ROLES.getDescription());
                        addExtensionIfPresent(ccTask, CC_GROUPS.getCode(), asCsvString(data.get(CC_GROUPS.getCode())), CC_GROUPS.getDescription());
                        addExtensionIfPresent(ccTask, CC_DEPTS.getCode(), asCsvString(data.get(CC_DEPTS.getCode())), CC_DEPTS.getDescription());
                        process.addFlowElement(ccTask);
                    }
                    case "exclusiveGateway" -> {
                        ExclusiveGateway gateway = new ExclusiveGateway();
                        gateway.setId(node.getId());
                        gateway.setName(asString(data.get("label")));
                        gateway.setDocumentation(asString(data.get("description")));
                        exclusiveGatewayIds.add(node.getId());
                        process.addFlowElement(gateway);
                    }
                    case "parallelGateway" -> {
                        ParallelGateway gateway = new ParallelGateway();
                        gateway.setId(node.getId());
                        gateway.setName(asString(data.get("label")));
                        gateway.setDocumentation(asString(data.get("description")));
                        process.addFlowElement(gateway);
                    }
                    case "inclusiveGateway" -> {
                        InclusiveGateway gateway = new InclusiveGateway();
                        gateway.setId(node.getId());
                        gateway.setName(asString(data.get("label")));
                        gateway.setDocumentation(asString(data.get("description")));
                        inclusiveGatewayIds.add(node.getId());
                        process.addFlowElement(gateway);
                    }
                    case "endEvent" -> {
                        EndEvent endEvent = new EndEvent();
                        endEvent.setId(node.getId());
                        endEvent.setName(asString(data.get("label")));
                        endEvent.setDocumentation(asString(data.get("description")));
                        process.addFlowElement(endEvent);
                    }
                    default -> {
                        // 忽略未识别的辅助画布节点类型（发布强校验阶段显式拦截）
                    }
                }
            }
        }

        List<DesignerEdge> edges = rawData.getEdges();
        if (!CollectionUtils.isEmpty(edges)) {
            Map<String, Integer> outgoingCounts = new HashMap<>();
            for (DesignerEdge edge : edges) {
                if (edge != null && StringUtils.hasText(edge.getSource())) {
                    outgoingCounts.merge(edge.getSource(), 1, Integer::sum);
                }
            }
            for (DesignerEdge edge : edges) {
                if (edge == null) {
                    continue;
                }
                SequenceFlow sequenceFlow = new SequenceFlow(edge.getSource(), edge.getTarget());
                sequenceFlow.setId(edge.getId());
                Map<String, Object> data = edge.getData() == null ? Collections.emptyMap() : edge.getData();
                String edgeLabel = asString(data.get("label"));
                sequenceFlow.setName(StringUtils.hasText(edgeLabel) ? edgeLabel : edge.getLabel());
                sequenceFlow.setDocumentation(asString(data.get("description")));

                // 仅对分叉排他/包容网关（出线 >= 2）生成条件连线；单出线汇聚网关直接无条件流转
                boolean isExclusive = exclusiveGatewayIds.contains(edge.getSource());
                boolean isInclusive = inclusiveGatewayIds.contains(edge.getSource());
                if ((isExclusive || isInclusive) && outgoingCounts.getOrDefault(edge.getSource(), 0) >= 2) {
                    handleGatewayFlow(process, edge, sequenceFlow, data, gatewayConditions, isExclusive);
                }
                process.addFlowElement(sequenceFlow);
                if (process.getFlowElement(edge.getSource()) instanceof FlowNode srcNode) {
                    srcNode.getOutgoingFlows().add(sequenceFlow);
                }
                if (process.getFlowElement(edge.getTarget()) instanceof FlowNode tgtNode) {
                    tgtNode.getIncomingFlows().add(sequenceFlow);
                }
            }
        }

        bpmnModel.addProcess(process);
        String xmlStr = toXmlSafely(bpmnModel);
        return new BpmnBuildResult(bpmnModel, xmlStr, gatewayConditions, nodeFormBindings, nodeFieldPermissions);
    }

    /**
     * 将 {@link BpmnModel} 序列化为 UTF-8 BPMN 2.0 XML
     */
    public String toXml(BpmnModel bpmnModel) {
        BpmnXMLConverter converter = new BpmnXMLConverter();
        byte[] xmlBytes = converter.convertToXML(bpmnModel);
        return new String(xmlBytes, StandardCharsets.UTF_8);
    }

    private String toXmlSafely(BpmnModel bpmnModel) {
        try {
            return toXml(bpmnModel);
        } catch (Exception e) {
            log.debug("草稿画布尚未完整，暂无法序列化 BPMN XML: {}", e.getMessage());
            return null;
        }
    }

    private void collectNodeFormAndPermissions(String nodeId,
                                               ProcessDefinitionFormDO globalForm,
                                               Map<String, Object> data,
                                               List<ProcessDefinitionFormDO> bindings,
                                               List<ProcessNodeFieldPermissionDO> permissions) {
        Boolean inheritMainForm = asBoolean(data.get("inheritMainForm"));
        if (globalForm != null
                && StringUtils.hasText(globalForm.getFormId())
                && StringUtils.hasText(globalForm.getFormVersion())
                && Boolean.TRUE.equals(inheritMainForm)) {
            bindings.add(new ProcessDefinitionFormDO()
                    .setBindType(ProcessConstants.BIND_TYPE_NODE)
                    .setNodeId(nodeId)
                    .setInheritMainForm(ProcessConstants.INHERIT_MAIN_FORM_YES));
            permissions.addAll(extractNodeFieldPermissions(nodeId, data));
        }
    }

    private List<ProcessNodeFieldPermissionDO> extractNodeFieldPermissions(String nodeId, Map<String, Object> data) {
        Object rawPermissions = data.get("fieldPermissions");
        if (rawPermissions == null) {
            return Collections.emptyList();
        }
        List<ProcessNodeFieldPermissionDO> parsed;
        try {
            parsed = ProcessJsonCodec.MAPPER.convertValue(rawPermissions, new TypeReference<>() {
            });
        } catch (IllegalArgumentException e) {
            log.debug("节点 {} 的 fieldPermissions 暂不可解析，跳过派生写入: {}", nodeId, e.getMessage());
            return Collections.emptyList();
        }
        if (CollectionUtils.isEmpty(parsed)) {
            return Collections.emptyList();
        }
        List<ProcessNodeFieldPermissionDO> result = new ArrayList<>();
        for (ProcessNodeFieldPermissionDO item : parsed) {
            if (item != null
                    && StringUtils.hasText(item.getFieldKey())
                    && ProcessConstants.VALID_FIELD_PERMISSIONS.contains(item.getPermission())) {
                result.add(new ProcessNodeFieldPermissionDO()
                        .setNodeId(nodeId)
                        .setFieldKey(item.getFieldKey())
                        .setPermission(item.getPermission()));
            }
        }
        return result;
    }

    private void handleGatewayFlow(Process process,
                                   DesignerEdge edge,
                                   SequenceFlow sequenceFlow,
                                   Map<String, Object> data,
                                   List<ProcessGatewayConditionVO> gatewayConditions,
                                   boolean isExclusive) {
        Boolean isDefault = asBoolean(data.get("isDefault"));
        String conditionType = asString(data.get("conditionType"));
        String nativeExpression = asString(data.get("nativeExpression"));

        ProcessGatewayConditionVO condition = new ProcessGatewayConditionVO()
                .setSequenceFlowId(edge.getId())
                .setSourceNodeId(edge.getSource())
                .setTargetNodeId(edge.getTarget());

        if (Boolean.TRUE.equals(isDefault)) {
            condition.setIsDefault(true);
            FlowElement sourceElement = process.getFlowElement(edge.getSource());
            if (isExclusive && sourceElement instanceof ExclusiveGateway gateway) {
                gateway.setDefaultFlow(edge.getId());
            } else if (!isExclusive && sourceElement instanceof InclusiveGateway gateway) {
                gateway.setDefaultFlow(edge.getId());
            }
        } else {
            condition.setIsDefault(false);
            if (ProcessConstants.CONDITION_TYPE_NATIVE.equals(conditionType)) {
                condition.setConditionType(ProcessConstants.CONDITION_TYPE_NATIVE)
                        .setNativeExpression(nativeExpression);
                sequenceFlow.setConditionExpression(nativeExpression);
            } else if (ProcessConstants.CONDITION_TYPE_CUSTOM.equals(conditionType) || !StringUtils.hasText(conditionType)) {
                condition.setConditionType(StringUtils.hasText(conditionType)
                        ? ProcessConstants.CONDITION_TYPE_CUSTOM
                        : null);
                sequenceFlow.setConditionExpression(
                        "${gatewayConditionEvaluator.evaluate(execution, '" + edge.getSource() + "', '" + edge.getId() + "')}");
                Object rawRuleTree = data.get("ruleTree");
                if (rawRuleTree != null) {
                    try {
                        List<ProcessGatewayConditionNodeVO> ruleTree = ProcessJsonCodec.MAPPER.convertValue(
                                rawRuleTree, new TypeReference<>() {
                                });
                        condition.setRuleTree(ruleTree);
                    } catch (IllegalArgumentException e) {
                        log.debug("连线 {} 的 ruleTree 暂不可解析，跳过派生写入: {}", edge.getId(), e.getMessage());
                    }
                }
            } else {
                condition.setConditionType(conditionType);
            }
        }
        gatewayConditions.add(condition);
    }

    private void setUserTaskExtensionElements(UserTask userTask, Map<String, Object> data) {
        addExtensionIfPresent(userTask, ASSIGNEE_STRATEGY.getCode(), asString(data.get(ASSIGNEE_STRATEGY.getCode())), ASSIGNEE_STRATEGY.getDescription());
        addExtensionIfPresent(userTask, APPROVAL_MODE.getCode(), asString(data.get(APPROVAL_MODE.getCode())), APPROVAL_MODE.getDescription());
        addExtensionIfPresent(userTask, AUTO_APPROVE_IF_SELF.getCode(), asString(data.get(AUTO_APPROVE_IF_SELF.getCode())), AUTO_APPROVE_IF_SELF.getDescription());
        addExtensionIfPresent(userTask, CANDIDATE_USERS.getCode(), asString(data.get(CANDIDATE_USERS.getCode())), CANDIDATE_USERS.getDescription());
        addExtensionIfPresent(userTask, CANDIDATE_ROLES.getCode(), asString(data.get(CANDIDATE_ROLES.getCode())), CANDIDATE_ROLES.getDescription());
        addExtensionIfPresent(userTask, CANDIDATE_GROUPS.getCode(), asString(data.get(CANDIDATE_GROUPS.getCode())), CANDIDATE_GROUPS.getDescription());
        addExtensionIfPresent(userTask, CANDIDATE_DEPTS.getCode(), asString(data.get(CANDIDATE_DEPTS.getCode())), CANDIDATE_DEPTS.getDescription());
        addExtensionIfPresent(userTask, PASS_RATE.getCode(), asString(data.get(PASS_RATE.getCode())), PASS_RATE.getDescription());
        addExtensionIfPresent(userTask, RANDOM_COUNT.getCode(), asString(data.get(RANDOM_COUNT.getCode())), RANDOM_COUNT.getDescription());
        addExtensionIfPresent(userTask, ACTION_BUTTONS.getCode(), asString(data.get(ACTION_BUTTONS.getCode())), ACTION_BUTTONS.getDescription());

        String backType = asString(data.get(BACK_TYPE.getCode()));
        addExtensionIfPresent(userTask, BACK_TYPE.getCode(), backType, BACK_TYPE.getDescription());
        addExtensionIfPresent(userTask, BACK_NODE_ID.getCode(), asString(data.get(BACK_NODE_ID.getCode())), BACK_NODE_ID.getDescription());

        String backAssigneePolicy = asString(data.get(BACK_ASSIGNEE_POLICY.getCode()));
        if (StringUtils.hasText(backType) && !StringUtils.hasText(backAssigneePolicy)) {
            backAssigneePolicy = BackAssigneePolicyEnum.AUTO.getCode();
        }
        addExtensionIfPresent(userTask, BACK_ASSIGNEE_POLICY.getCode(), backAssigneePolicy, BACK_ASSIGNEE_POLICY.getDescription());
        addExtensionIfPresent(userTask, BACK_RETURN_STRATEGY.getCode(), asString(data.get(BACK_RETURN_STRATEGY.getCode())), BACK_RETURN_STRATEGY.getDescription());
        addExtensionIfPresent(userTask, BACK_GATEWAY_GUARD.getCode(), asFlexibleBooleanString(data.get(BACK_GATEWAY_GUARD.getCode())), BACK_GATEWAY_GUARD.getDescription());
        addExtensionIfPresent(userTask, BACK_TARGET_ALLOWED.getCode(), asFlexibleBooleanString(data.get(BACK_TARGET_ALLOWED.getCode())), BACK_TARGET_ALLOWED.getDescription());
        addExtensionIfPresent(userTask, BACK_CANDIDATE_NODE_IDS.getCode(), asCsvString(data.get(BACK_CANDIDATE_NODE_IDS.getCode())), BACK_CANDIDATE_NODE_IDS.getDescription());
        addExtensionIfPresent(userTask, BACK_MULTI_INSTANCE_POLICY.getCode(), asString(data.get(BACK_MULTI_INSTANCE_POLICY.getCode())), BACK_MULTI_INSTANCE_POLICY.getDescription());
        addExtensionIfPresent(userTask, BACK_PARALLEL_POLICY.getCode(), asString(data.get(BACK_PARALLEL_POLICY.getCode())), BACK_PARALLEL_POLICY.getDescription());
        addExtensionIfPresent(userTask, TRANSFER_SCOPE.getCode(), asString(data.get(TRANSFER_SCOPE.getCode())), TRANSFER_SCOPE.getDescription());
        addExtensionIfPresent(userTask, TRANSFER_USERS.getCode(), asCsvString(data.get(TRANSFER_USERS.getCode())), TRANSFER_USERS.getDescription());
        addExtensionIfPresent(userTask, TRANSFER_ROLES.getCode(), asCsvString(data.get(TRANSFER_ROLES.getCode())), TRANSFER_ROLES.getDescription());
        addExtensionIfPresent(userTask, TRANSFER_GROUPS.getCode(), asCsvString(data.get(TRANSFER_GROUPS.getCode())), TRANSFER_GROUPS.getDescription());
        addExtensionIfPresent(userTask, TRANSFER_DEPTS.getCode(), asCsvString(data.get(TRANSFER_DEPTS.getCode())), TRANSFER_DEPTS.getDescription());
        addExtensionIfPresent(userTask, DELEGATE_SCOPE.getCode(), asString(data.get(DELEGATE_SCOPE.getCode())), DELEGATE_SCOPE.getDescription());
        addExtensionIfPresent(userTask, DELEGATE_USERS.getCode(), asCsvString(data.get(DELEGATE_USERS.getCode())), DELEGATE_USERS.getDescription());
        addExtensionIfPresent(userTask, DELEGATE_ROLES.getCode(), asCsvString(data.get(DELEGATE_ROLES.getCode())), DELEGATE_ROLES.getDescription());
        addExtensionIfPresent(userTask, DELEGATE_GROUPS.getCode(), asCsvString(data.get(DELEGATE_GROUPS.getCode())), DELEGATE_GROUPS.getDescription());
        addExtensionIfPresent(userTask, DELEGATE_DEPTS.getCode(), asCsvString(data.get(DELEGATE_DEPTS.getCode())), DELEGATE_DEPTS.getDescription());
        addCopyScopeExtensions(userTask, data);
    }

    private void setStartEventExtensionElements(StartEvent startEvent, Map<String, Object> data) {
        addExtensionIfPresent(startEvent, ALLOW_COPY.getCode(), asFlexibleBooleanString(data.get(ALLOW_COPY.getCode())), ALLOW_COPY.getDescription());
        addCopyScopeExtensions(startEvent, data);
    }

    private void addCopyScopeExtensions(BaseElement element, Map<String, Object> data) {
        addExtensionIfPresent(element, COPY_SCOPE.getCode(), asString(data.get(COPY_SCOPE.getCode())), COPY_SCOPE.getDescription());
        addExtensionIfPresent(element, COPY_USERS.getCode(), asCsvString(data.get(COPY_USERS.getCode())), COPY_USERS.getDescription());
        addExtensionIfPresent(element, COPY_ROLES.getCode(), asCsvString(data.get(COPY_ROLES.getCode())), COPY_ROLES.getDescription());
        addExtensionIfPresent(element, COPY_GROUPS.getCode(), asCsvString(data.get(COPY_GROUPS.getCode())), COPY_GROUPS.getDescription());
        addExtensionIfPresent(element, COPY_DEPTS.getCode(), asCsvString(data.get(COPY_DEPTS.getCode())), COPY_DEPTS.getDescription());
    }

    private void setServiceTaskExtensionElements(ServiceTask serviceTask, Map<String, Object> data) {
        String delegateExpression = asString(data.get(ProcessConstants.SERVICE_TASK_DELEGATE_EXPRESSION));
        Boolean async = asBoolean(data.get(ProcessConstants.SERVICE_TASK_ASYNC));
        if (StringUtils.hasText(delegateExpression)) {
            serviceTask.setImplementationType(ProcessConstants.SERVICE_TASK_DELEGATE_EXPRESSION);
            String trimmed = delegateExpression.trim();
            String expr = trimmed.startsWith("${") ? trimmed : "${" + trimmed + "}";
            serviceTask.setImplementation(expr);
        }
        if (Boolean.TRUE.equals(async)) {
            serviceTask.setAsynchronous(true);
        }
    }

    private void addExtensionIfPresent(BaseElement element, String name, String value, String desc) {
        if (!StringUtils.hasText(value) || "null".equals(value)) {
            return;
        }
        ExtensionElement ext = new ExtensionElement();
        ext.setNamespacePrefix(ProcessConstants.FLOWABLE_PREFIX);
        ext.setNamespace(ProcessConstants.FLOWABLE_NAMESPACE);
        ext.setName(name);
        ext.setElementText(value);
        ext.addAttribute(new ExtensionAttribute("desc", desc));
        element.addExtensionElement(ext);
    }

    private String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private Boolean asBoolean(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        if (value instanceof String s && !s.isBlank()) {
            return Boolean.parseBoolean(s.trim());
        }
        return null;
    }

    private String asFlexibleBooleanString(Object value) {
        Boolean parsed = ApprovalContext.parseFlexibleBoolean(value);
        if (parsed != null) {
            return parsed.toString();
        }
        String text = asString(value);
        return StringUtils.hasText(text) && !"null".equalsIgnoreCase(text.trim()) ? text.trim() : null;
    }

    private String asCsvString(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Collection<?> collection) {
            return collection.stream()
                    .filter(Objects::nonNull)
                    .map(String::valueOf)
                    .map(String::trim)
                    .filter(StringUtils::hasText)
                    .collect(Collectors.joining(","));
        }
        return asString(value);
    }

}
