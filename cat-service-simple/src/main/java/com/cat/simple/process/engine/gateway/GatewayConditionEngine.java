package com.cat.simple.process.engine.gateway;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.mapper.ProcessGatewayConditionMapper;
import com.cat.simple.process.mapper.ProcessGatewayConditionNodeMapper;
import com.cat.simple.process.model.entity.ProcessGatewayConditionDO;
import com.cat.simple.process.model.entity.ProcessGatewayConditionNodeDO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionNodeVO;
import com.cat.simple.process.service.ProcessFormService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 网关条件规则树加载与求值引擎
 */
@Component
@RequiredArgsConstructor
public class GatewayConditionEngine {

    private final ProcessGatewayConditionMapper conditionMapper;
    private final ProcessGatewayConditionNodeMapper nodeMapper;
    private final ConditionOperatorRegistry operatorRegistry;
    private final ConditionValueResolver valueResolver;
    private final ProcessFormService processFormService;

    /**
     * 评估指定流程定义版本下某条连线的 CUSTOM 规则树是否命中
     */
    public boolean evaluate(Integer processDefinitionId,
                            String version,
                            String sequenceFlowId,
                            Integer bizProcessInstanceId,
                            Map<String, Object> processVariables) {
        ProcessGatewayConditionDO condition = conditionMapper.selectOne(
                Wrappers.<ProcessGatewayConditionDO>lambdaQuery()
                        .eq(ProcessGatewayConditionDO::getProcessDefinitionId, processDefinitionId)
                        .eq(ProcessGatewayConditionDO::getVersion, version)
                        .eq(ProcessGatewayConditionDO::getSequenceFlowId, sequenceFlowId)
                        .eq(ProcessGatewayConditionDO::getConditionType, ProcessConstants.CONDITION_TYPE_CUSTOM));

        if (condition == null || Boolean.TRUE.equals(condition.getIsDefault())) {
            return false;
        }
        List<ProcessGatewayConditionNodeVO> ruleTree = loadRuleTree(condition.getId());
        if (CollectionUtils.isEmpty(ruleTree)) {
            return true;
        }
        Map<String, Object> globalFormValues = bizProcessInstanceId == null
                ? Collections.emptyMap()
                : processFormService.getGlobalFieldValues(bizProcessInstanceId);
        ConditionValueContext context = new ConditionValueContext(globalFormValues, processVariables);
        return evaluateTree(ruleTree, context);
    }

    /**
     * 加载并组装指定条件配置的规则树视图（按同级 {@code sort} 升序）
     */
    public List<ProcessGatewayConditionNodeVO> loadRuleTree(Long conditionId) {
        List<ProcessGatewayConditionNodeDO> nodes = nodeMapper.selectList(
                Wrappers.<ProcessGatewayConditionNodeDO>lambdaQuery()
                        .eq(ProcessGatewayConditionNodeDO::getConditionId, conditionId)
                        .orderByAsc(ProcessGatewayConditionNodeDO::getSort, ProcessGatewayConditionNodeDO::getId));
        if (CollectionUtils.isEmpty(nodes)) {
            return Collections.emptyList();
        }
        Map<Long, List<ProcessGatewayConditionNodeVO>> parentToChildren = new HashMap<>();
        for (ProcessGatewayConditionNodeDO entity : nodes) {
            ProcessGatewayConditionNodeVO vo = new ProcessGatewayConditionNodeVO()
                    .setId(entity.getId())
                    .setParentId(entity.getParentId())
                    .setNodeType(entity.getNodeType())
                    .setCategory(entity.getCategory())
                    .setFieldKey(entity.getFieldKey())
                    .setOperator(entity.getOperator())
                    .setValue(entity.getValue())
                    .setSort(entity.getSort());
            long parentKey = entity.getParentId() == null ? 0L : entity.getParentId();
            parentToChildren.computeIfAbsent(parentKey, k -> new ArrayList<>()).add(vo);
        }
        List<ProcessGatewayConditionNodeVO> roots = parentToChildren.getOrDefault(0L, Collections.emptyList());
        for (ProcessGatewayConditionNodeVO root : roots) {
            attachChildren(root, parentToChildren);
        }
        return roots;
    }

    /**
     * 对规则树列表求值（多个根节点之间按逻辑与处理）
     */
    public boolean evaluateTree(List<ProcessGatewayConditionNodeVO> roots, ConditionValueContext context) {
        if (CollectionUtils.isEmpty(roots)) {
            return true;
        }
        for (ProcessGatewayConditionNodeVO root : roots) {
            if (!evaluateNode(root, context)) {
                return false;
            }
        }
        return true;
    }

    private void attachChildren(ProcessGatewayConditionNodeVO parent,
                                Map<Long, List<ProcessGatewayConditionNodeVO>> parentToChildren) {
        List<ProcessGatewayConditionNodeVO> children = parentToChildren.get(parent.getId());
        if (!CollectionUtils.isEmpty(children)) {
            parent.setChildren(children);
            for (ProcessGatewayConditionNodeVO child : children) {
                attachChildren(child, parentToChildren);
            }
        }
    }

    private boolean evaluateNode(ProcessGatewayConditionNodeVO node, ConditionValueContext context) {
        if (node == null || node.getNodeType() == null) {
            return true;
        }
        return switch (node.getNodeType()) {
            case ProcessConstants.RULE_NODE_AND -> {
                if (CollectionUtils.isEmpty(node.getChildren())) {
                    yield true;
                }
                yield node.getChildren().stream().allMatch(child -> evaluateNode(child, context));
            }
            case ProcessConstants.RULE_NODE_OR -> {
                if (CollectionUtils.isEmpty(node.getChildren())) {
                    yield true;
                }
                yield node.getChildren().stream().anyMatch(child -> evaluateNode(child, context));
            }
            case ProcessConstants.RULE_NODE_CONDITION -> {
                Object actualValue = valueResolver.resolve(node.getCategory(), node.getFieldKey(), context);
                ConditionOperator operator = operatorRegistry.get(node.getOperator());
                yield operator.compare(actualValue, node.getValue());
            }
            default -> false;
        };
    }

}
