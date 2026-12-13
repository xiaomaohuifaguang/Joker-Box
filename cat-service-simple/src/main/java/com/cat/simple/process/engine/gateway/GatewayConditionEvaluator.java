package com.cat.simple.process.engine.gateway;

import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.DelegateExecution;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Flowable JUEL 网关条件求值入口 Bean（Bean 名 {@code gatewayConditionEvaluator}）
 * <p>
 * 对应 BPMN 连线表达式：{@code ${gatewayConditionEvaluator.evaluate(execution, 'gatewayId', 'sequenceFlowId')}}
 * </p>
 */
@Slf4j
@Component("gatewayConditionEvaluator")
@RequiredArgsConstructor
public class GatewayConditionEvaluator {

    private final GatewayConditionEngine gatewayConditionEngine;
    private final ProcessInstanceMapper processInstanceMapper;

    public boolean evaluate(DelegateExecution execution, String gatewayId, String sequenceFlowId) {
        if (execution == null || !StringUtils.hasText(gatewayId) || !StringUtils.hasText(sequenceFlowId)) {
            return false;
        }
        String businessKey = execution.getProcessInstanceBusinessKey();
        if (!StringUtils.hasText(businessKey)) {
            log.warn("网关条件评估缺少 businessKey: gatewayId={}, sequenceFlowId={}", gatewayId, sequenceFlowId);
            return false;
        }
        Integer bizInstanceId;
        try {
            bizInstanceId = Integer.valueOf(businessKey);
        } catch (NumberFormatException e) {
            log.warn("网关条件评估 businessKey 非数字: {}", businessKey);
            return false;
        }
        ProcessInstanceDO instance = processInstanceMapper.selectById(bizInstanceId);
        if (instance == null) {
            log.warn("网关条件评估未找到流程实例: id={}", bizInstanceId);
            return false;
        }
        return gatewayConditionEngine.evaluate(
                instance.getProcessDefinitionId(),
                instance.getProcessDefinitionVersion(),
                sequenceFlowId,
                instance.getId(),
                execution.getVariables());
    }

}
