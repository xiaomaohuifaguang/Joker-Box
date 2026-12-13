package com.cat.simple.process.engine.listener;

import com.cat.simple.process.constant.ProcessConstants;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.event.AbstractFlowableEngineEventListener;
import org.flowable.engine.delegate.event.FlowableActivityEvent;
import org.flowable.engine.delegate.event.FlowableMultiInstanceActivityEvent;
import org.flowable.engine.impl.persistence.entity.ExecutionEntity;
import org.flowable.engine.impl.util.CommandContextUtil;
import org.springframework.stereotype.Component;

/**
 * 节点审批轮次事件监听器：监听 {@code ACTIVITY_STARTED} 与 {@code MULTI_INSTANCE_ACTIVITY_STARTED}，
 * 为每个进入的 {@code userTask}（跳过多实例子执行）累加轮次变量
 */
@Slf4j
@Component
public class NodeRoundEventListener extends AbstractFlowableEngineEventListener {

    @Override
    protected void activityStarted(FlowableActivityEvent event) {
        countRound(event.getActivityType(), event.getActivityId(),
                event.getExecutionId(), event.getProcessInstanceId());
    }

    @Override
    protected void multiInstanceActivityStarted(FlowableMultiInstanceActivityEvent event) {
        countRound(event.getActivityType(), event.getActivityId(),
                event.getExecutionId(), event.getProcessInstanceId());
    }

    private void countRound(String activityType, String activityId,
                            String executionId, String processInstanceId) {
        if (!"userTask".equals(activityType)) {
            return;
        }
        ExecutionEntity execution = CommandContextUtil.getExecutionEntityManager().findById(executionId);
        if (execution == null) {
            return;
        }
        // 多实例子执行不单独递增轮次，由多实例根执行统一计数
        if (execution.getParent() != null && execution.getParent().isMultiInstanceRoot()) {
            return;
        }
        String varName = ProcessConstants.VAR_ROUND_PREFIX + activityId;
        Object cur = execution.getVariable(varName);
        int next = (cur instanceof Integer c) ? c + 1 : 1;
        execution.setVariable(varName, next);
        execution.setVariable(ProcessConstants.VAR_ROUND_PREFIX + executionId + "_" + activityId, next);
        log.debug("节点 [{}] 进入第 {} 轮, procInstId={}", activityId, next, processInstanceId);
    }

}
