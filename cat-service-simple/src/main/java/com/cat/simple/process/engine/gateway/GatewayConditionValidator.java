package com.cat.simple.process.engine.gateway;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.service.DynamicFormService;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.enums.NodeFieldCategoryEnum;
import com.cat.simple.process.model.vo.ProcessGatewayConditionNodeVO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 网关条件配置合法性校验器（保存与部署前强制执行）
 */
@Component
public class GatewayConditionValidator {

    private final ConditionOperatorRegistry operatorRegistry;
    private final DynamicFormService dynamicFormService;

    @Autowired
    public GatewayConditionValidator(ConditionOperatorRegistry operatorRegistry,
                                     DynamicFormService dynamicFormService) {
        this.operatorRegistry = operatorRegistry;
        this.dynamicFormService = dynamicFormService;
    }

    /**
     * 向后兼容构造器（供不绑定表单元数据的纯单测使用）
     */
    public GatewayConditionValidator(ConditionOperatorRegistry operatorRegistry) {
        this(operatorRegistry, null);
    }

    /**
     * 校验同一流程定义下的全部网关条件配置（无绑定全局表单重载）
     */
    public void validate(List<ProcessGatewayConditionVO> conditions) {
        validate(conditions, null, null);
    }

    /**
     * 校验同一流程定义下的全部网关条件配置（绑定全局表单时，对 {@code FORM_FIELD} 节点委托表单域做字段与维度校验）
     */
    public void validate(List<ProcessGatewayConditionVO> conditions, String formId, String formVersion) {
        if (CollectionUtils.isEmpty(conditions)) {
            return;
        }
        Set<String> sequenceFlowIds = new HashSet<>();
        Set<String> defaultGatewayIds = new HashSet<>();

        for (ProcessGatewayConditionVO condition : conditions) {
            if (condition == null) {
                continue;
            }
            validateBasicFields(condition);
            if (!sequenceFlowIds.add(condition.getSequenceFlowId())) {
                throw new BaseBusinessException("网关连线条件重复: " + condition.getSequenceFlowId());
            }
            if (Boolean.TRUE.equals(condition.getIsDefault()) && !defaultGatewayIds.add(condition.getSourceNodeId())) {
                throw new BaseBusinessException("网关 [" + condition.getSourceNodeId() + "] 只能有一个默认走向");
            }
            validateConditionContent(condition, formId, formVersion);
        }
    }

    private void validateBasicFields(ProcessGatewayConditionVO condition) {
        if (!StringUtils.hasText(condition.getSequenceFlowId())) {
            throw new BaseBusinessException("网关条件 sequenceFlowId 不能为空");
        }
        if (!StringUtils.hasText(condition.getSourceNodeId())) {
            throw new BaseBusinessException("网关条件 sourceNodeId 不能为空");
        }
        if (!StringUtils.hasText(condition.getTargetNodeId())) {
            throw new BaseBusinessException("网关条件 targetNodeId 不能为空");
        }
    }

    private void validateConditionContent(ProcessGatewayConditionVO condition, String formId, String formVersion) {
        if (Boolean.TRUE.equals(condition.getIsDefault())) {
            return;
        }
        String conditionType = condition.getConditionType();
        if (!StringUtils.hasText(conditionType)) {
            throw new BaseBusinessException("非默认网关连线必须设置 conditionType");
        }
        if (ProcessConstants.CONDITION_TYPE_NATIVE.equals(conditionType)) {
            if (!StringUtils.hasText(condition.getNativeExpression())) {
                throw new BaseBusinessException("NATIVE 模式网关条件必须填写 nativeExpression");
            }
        } else if (ProcessConstants.CONDITION_TYPE_CUSTOM.equals(conditionType)) {
            if (CollectionUtils.isEmpty(condition.getRuleTree())) {
                throw new BaseBusinessException("CUSTOM 模式网关条件必须配置 ruleTree");
            }
            for (ProcessGatewayConditionNodeVO root : condition.getRuleTree()) {
                validateRuleTreeNode(root, formId, formVersion);
            }
        } else {
            throw new BaseBusinessException("不支持的网关条件类型: " + conditionType);
        }
    }

    private void validateRuleTreeNode(ProcessGatewayConditionNodeVO node, String formId, String formVersion) {
        if (node == null) {
            throw new BaseBusinessException("规则树节点不能为空");
        }
        String nodeType = node.getNodeType();
        if (!StringUtils.hasText(nodeType)) {
            throw new BaseBusinessException("规则树节点 nodeType 不能为空");
        }
        if (ProcessConstants.RULE_NODE_AND.equals(nodeType) || ProcessConstants.RULE_NODE_OR.equals(nodeType)) {
            if (CollectionUtils.isEmpty(node.getChildren())) {
                throw new BaseBusinessException(nodeType + " 逻辑节点必须包含至少一个子节点");
            }
            for (ProcessGatewayConditionNodeVO child : node.getChildren()) {
                validateRuleTreeNode(child, formId, formVersion);
            }
        } else if (ProcessConstants.RULE_NODE_CONDITION.equals(nodeType)) {
            validateLeafCondition(node, formId, formVersion);
        } else {
            throw new BaseBusinessException("不支持的规则树节点类型: " + nodeType);
        }
    }

    private void validateLeafCondition(ProcessGatewayConditionNodeVO node, String formId, String formVersion) {
        if (node.getCategory() == null) {
            throw new BaseBusinessException("CONDITION 节点 category 不能为空");
        }
        if (!StringUtils.hasText(node.getFieldKey())) {
            throw new BaseBusinessException("CONDITION 节点 fieldKey 不能为空");
        }
        String operator = node.getOperator();
        if (!StringUtils.hasText(operator)) {
            throw new BaseBusinessException("不支持的 CONDITION 运算符: " + operator);
        }
        if (node.getCategory() == NodeFieldCategoryEnum.FORM_FIELD
                && dynamicFormService != null
                && StringUtils.hasText(formId)
                && StringUtils.hasText(formVersion)) {
            dynamicFormService.validateFieldCondition(
                    formId, formVersion, node.getFieldKey(), operator, node.getValue());
            return;
        }
        if (!operatorRegistry.isSupported(operator)) {
            throw new BaseBusinessException("不支持的 CONDITION 运算符: " + operator);
        }
        String normalizedOp = operator.trim().toUpperCase();
        if (ConditionOperatorRegistry.NO_VALUE_OPERATORS.contains(normalizedOp)) {
            return;
        }
        if (node.getValue() == null) {
            throw new BaseBusinessException("CONDITION 节点 value 不能为空");
        }
        if (ConditionOperatorRegistry.COLLECTION_OPERATORS.contains(normalizedOp)) {
            List<Object> candidates = ConditionCompareSupport.parseCandidates(node.getValue());
            if (candidates.isEmpty()) {
                throw new BaseBusinessException("IN / NOT_IN 条件的候选值列表不能为空");
            }
        }
    }

}
