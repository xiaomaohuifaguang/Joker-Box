package com.cat.simple.process.engine.gateway;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.service.DynamicFormService;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.enums.NodeFieldCategoryEnum;
import com.cat.simple.process.model.vo.ProcessGatewayConditionNodeVO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionVO;
import com.cat.simple.process.model.vo.ProcessValidationIssueVO;
import org.flowable.common.engine.impl.el.DefaultExpressionManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 网关条件配置合法性校验器
 * <p>
 * 支持全量结构化收集错误与风险警告（{@link #collectIssues}），同时保留单错抛出兼容重载 {@link #validate}。
 * </p>
 */
@Component
public class GatewayConditionValidator {

    private static final DefaultExpressionManager EXPRESSION_MANAGER = new DefaultExpressionManager(Collections.emptyMap());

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
     * 校验同一流程定义下的全部网关条件配置，不合规抛出首条 {@link BaseBusinessException}
     */
    public void validate(List<ProcessGatewayConditionVO> conditions, String formId, String formVersion) {
        List<ProcessValidationIssueVO> errors = new ArrayList<>();
        collectIssues(conditions, Collections.emptyMap(), Collections.emptyMap(), formId, formVersion,
                errors, new ArrayList<>());
        if (!errors.isEmpty()) {
            throw new BaseBusinessException(errors.get(0).getMessage());
        }
    }

    /**
     * 全量收集网关条件错误与分叉缺默认分支警告
     */
    public void collectIssues(List<ProcessGatewayConditionVO> conditions,
                              Map<String, String> nodeNames,
                              Map<String, String> edgeNames,
                              String formId,
                              String formVersion,
                              List<ProcessValidationIssueVO> errors,
                              List<ProcessValidationIssueVO> warnings) {
        if (CollectionUtils.isEmpty(conditions)) {
            return;
        }
        Set<String> sequenceFlowIds = new HashSet<>();
        Set<String> defaultGatewayIds = new HashSet<>();
        Map<String, Integer> gatewayFlowCounts = new LinkedHashMap<>();

        for (ProcessGatewayConditionVO condition : conditions) {
            if (condition == null) {
                continue;
            }
            String flowId = condition.getSequenceFlowId();
            String edgeName = edgeNames.getOrDefault(flowId, flowId);
            String sourceId = condition.getSourceNodeId();

            if (!StringUtils.hasText(flowId)) {
                errors.add(ProcessValidationIssueVO.global("ruleTree", "网关条件 sequenceFlowId 不能为空"));
                continue;
            }
            if (!StringUtils.hasText(sourceId)) {
                errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "topology", "网关条件 sourceNodeId 不能为空"));
                continue;
            }
            if (!StringUtils.hasText(condition.getTargetNodeId())) {
                errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "topology", "网关条件 targetNodeId 不能为空"));
                continue;
            }

            gatewayFlowCounts.merge(sourceId, 1, Integer::sum);

            if (!sequenceFlowIds.add(flowId)) {
                errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "conditionType", "网关连线条件重复: " + flowId));
                continue;
            }
            if (Boolean.TRUE.equals(condition.getIsDefault())) {
                if (!defaultGatewayIds.add(sourceId)) {
                    String gwName = nodeNames.getOrDefault(sourceId, sourceId);
                    errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "defaultFlow",
                            "网关 [" + gwName + "] 只能有一个默认走向"));
                }
                continue;
            }
            validateConditionContent(condition, edgeName, formId, formVersion, errors);
        }

        // 分叉排他/包容网关（出线 >= 2）未配置默认分支统一记为 warning（不阻断发布）
        for (Map.Entry<String, Integer> entry : gatewayFlowCounts.entrySet()) {
            String gwId = entry.getKey();
            if (entry.getValue() >= 2 && !defaultGatewayIds.contains(gwId)) {
                String gwName = nodeNames.getOrDefault(gwId, gwId);
                warnings.add(ProcessValidationIssueVO.node(gwId, gwName, "defaultFlow",
                        "网关 [" + gwName + "] 未配置默认分支，若运行时所有条件均不命中将无法流转"));
            }
        }
    }

    private void validateConditionContent(ProcessGatewayConditionVO condition,
                                          String edgeName,
                                          String formId,
                                          String formVersion,
                                          List<ProcessValidationIssueVO> errors) {
        String flowId = condition.getSequenceFlowId();
        String conditionType = condition.getConditionType();
        if (!StringUtils.hasText(conditionType)) {
            errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "conditionType",
                    "连线 [" + edgeName + "] 未配置条件且未设为默认分支"));
            return;
        }
        if (ProcessConstants.CONDITION_TYPE_NATIVE.equals(conditionType)) {
            String expr = condition.getNativeExpression();
            if (!StringUtils.hasText(expr)) {
                errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "nativeExpression",
                        "连线 [" + edgeName + "] NATIVE 模式必须填写条件表达式"));
                return;
            }
            try {
                EXPRESSION_MANAGER.createExpression(expr.trim());
            } catch (Exception e) {
                errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "nativeExpression",
                        "连线 [" + edgeName + "] JUEL 条件表达式语法不合法: " + e.getMessage()));
            }
        } else if (ProcessConstants.CONDITION_TYPE_CUSTOM.equals(conditionType)) {
            if (CollectionUtils.isEmpty(condition.getRuleTree())) {
                errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree",
                        "连线 [" + edgeName + "] 未配置条件规则树且未设为默认分支"));
                return;
            }
            for (ProcessGatewayConditionNodeVO root : condition.getRuleTree()) {
                validateRuleTreeNode(flowId, edgeName, root, formId, formVersion, errors);
            }
        } else {
            errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "conditionType",
                    "连线 [" + edgeName + "] 不支持的网关条件类型: " + conditionType));
        }
    }

    private void validateRuleTreeNode(String flowId,
                                      String edgeName,
                                      ProcessGatewayConditionNodeVO node,
                                      String formId,
                                      String formVersion,
                                      List<ProcessValidationIssueVO> errors) {
        if (node == null) {
            errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree", "规则树节点不能为空"));
            return;
        }
        String nodeType = node.getNodeType();
        if (!StringUtils.hasText(nodeType)) {
            errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree", "规则树节点 nodeType 不能为空"));
            return;
        }
        if (ProcessConstants.RULE_NODE_AND.equals(nodeType) || ProcessConstants.RULE_NODE_OR.equals(nodeType)) {
            if (CollectionUtils.isEmpty(node.getChildren())) {
                errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree",
                        "连线 [" + edgeName + "] 的 " + nodeType + " 逻辑节点必须包含至少一个子条件"));
                return;
            }
            for (ProcessGatewayConditionNodeVO child : node.getChildren()) {
                validateRuleTreeNode(flowId, edgeName, child, formId, formVersion, errors);
            }
        } else if (ProcessConstants.RULE_NODE_CONDITION.equals(nodeType)) {
            validateLeafCondition(flowId, edgeName, node, formId, formVersion, errors);
        } else {
            errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree",
                    "连线 [" + edgeName + "] 不支持的规则树节点类型: " + nodeType));
        }
    }

    private void validateLeafCondition(String flowId,
                                       String edgeName,
                                       ProcessGatewayConditionNodeVO node,
                                       String formId,
                                       String formVersion,
                                       List<ProcessValidationIssueVO> errors) {
        if (node.getCategory() == null) {
            errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree", "CONDITION 节点 category 不能为空"));
            return;
        }
        if (!StringUtils.hasText(node.getFieldKey())) {
            errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree", "CONDITION 节点 fieldKey 不能为空"));
            return;
        }
        String operator = node.getOperator();
        if (!StringUtils.hasText(operator)) {
            errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree", "不支持的 CONDITION 运算符: " + operator));
            return;
        }
        String normalizedOp = operator.trim().toUpperCase();

        if (node.getCategory() == NodeFieldCategoryEnum.FORM_FIELD && dynamicFormService != null) {
            if (!StringUtils.hasText(formId) || !StringUtils.hasText(formVersion)) {
                errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree",
                        "连线 [" + edgeName + "] 引用了表单字段 [" + node.getFieldKey() + "]，但流程未绑定全局表单"));
                return;
            }
            try {
                dynamicFormService.validateFieldCondition(
                        formId, formVersion, node.getFieldKey(), operator, node.getValue());
            } catch (BaseBusinessException e) {
                errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree", e.getMessage()));
                return;
            }
            if (ConditionOperatorRegistry.REGEX.equals(normalizedOp) && node.getValue() != null) {
                validateRegexSyntax(flowId, edgeName, node.getValue(), errors);
            }
            return;
        }

        if (!operatorRegistry.isSupported(operator)) {
            errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree", "不支持的 CONDITION 运算符: " + operator));
            return;
        }
        if (ConditionOperatorRegistry.NO_VALUE_OPERATORS.contains(normalizedOp)) {
            return;
        }
        if (node.getValue() == null) {
            errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree", "CONDITION 节点 value 不能为空"));
            return;
        }
        if (ConditionOperatorRegistry.COLLECTION_OPERATORS.contains(normalizedOp)) {
            List<Object> candidates = ConditionCompareSupport.parseCandidates(node.getValue());
            if (candidates.isEmpty()) {
                errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree",
                        "IN / NOT_IN 条件的候选值列表不能为空"));
            }
        } else if (ConditionOperatorRegistry.REGEX.equals(normalizedOp)) {
            validateRegexSyntax(flowId, edgeName, node.getValue(), errors);
        }
    }

    private void validateRegexSyntax(String flowId,
                                     String edgeName,
                                     Object rawRegex,
                                     List<ProcessValidationIssueVO> errors) {
        String regex = String.valueOf(rawRegex);
        try {
            Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            errors.add(ProcessValidationIssueVO.edge(flowId, edgeName, "ruleTree",
                    "连线 [" + edgeName + "] 正则表达式不合法: " + regex));
        }
    }

}
