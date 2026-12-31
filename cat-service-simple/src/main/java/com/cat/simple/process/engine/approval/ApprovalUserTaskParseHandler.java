package com.cat.simple.process.engine.approval;

import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.model.BaseElement;
import org.flowable.bpmn.model.FlowableListener;
import org.flowable.bpmn.model.ImplementationType;
import org.flowable.bpmn.model.MultiInstanceLoopCharacteristics;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.impl.bpmn.parser.BpmnParse;
import org.flowable.engine.parse.BpmnParseHandler;
import org.flowable.task.service.delegate.TaskListener;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

/**
 * BPMN Pre-parse 处理器：把 {@link UserTask} 的 {@code <flowable:*>} 扩展元素转译为 Flowable 原生多实例、
 * 办理人/候选人表达式与任务创建监听器
 */
@Slf4j
public class ApprovalUserTaskParseHandler implements BpmnParseHandler {

    public static final String ASSIGNEE_VARIABLE = "approvalAssignee";
    public static final String COLLECTION_EXPRESSION = "${candidateResolver.resolveAssignees(execution)}";
    public static final String LISTENER_EXPRESSION = "${approvalTaskCreateListener}";
    public static final String SINGLE_ASSIGNEE_EXPRESSION = "${candidateResolver.resolveSingleAssignee(execution)}";
    public static final String CANDIDATE_USERS_EXPRESSION = "${candidateResolver.resolveCandidateUsers(execution)}";

    @Override
    public Collection<Class<? extends BaseElement>> getHandledTypes() {
        return List.of(UserTask.class);
    }

    @Override
    public void parse(BpmnParse bpmnParse, BaseElement element) {
        if (!(element instanceof UserTask userTask)) {
            return;
        }
        ApprovalContext ctx = ApprovalContext.from(userTask);
        if (ctx == null) {
            return;
        }
        registerCreateListener(userTask);
        switch (ctx.approvalMode()) {
            case COUNTERSIGN ->
                    setupMultiInstance(userTask, false, completionByPassRate(ctx.passRate()));
            case SEQUENTIAL_COUNTERSIGN ->
                    setupMultiInstance(userTask, true, completionByPassRate(BigDecimal.ONE));
            case OR_SIGN ->
                    setupMultiInstance(userTask, false, "${nrOfCompletedInstances >= 1}");
            case SINGLE ->
                    userTask.setAssignee(SINGLE_ASSIGNEE_EXPRESSION);
            case CLAIM ->
                    userTask.setCandidateUsers(List.of(CANDIDATE_USERS_EXPRESSION));
        }
        log.debug("已解析审批节点 id={}, strategy={}, mode={}, passRate={}",
                userTask.getId(), ctx.assigneeStrategy(), ctx.approvalMode(), ctx.passRate());
    }

    private void registerCreateListener(UserTask userTask) {
        boolean exists = userTask.getTaskListeners().stream()
                .anyMatch(l -> TaskListener.EVENTNAME_CREATE.equals(l.getEvent())
                        && LISTENER_EXPRESSION.equals(l.getImplementation()));
        if (exists) {
            return;
        }
        FlowableListener listener = new FlowableListener();
        listener.setEvent(TaskListener.EVENTNAME_CREATE);
        listener.setImplementationType(ImplementationType.IMPLEMENTATION_TYPE_DELEGATEEXPRESSION);
        listener.setImplementation(LISTENER_EXPRESSION);
        userTask.getTaskListeners().add(listener);
    }

    private void setupMultiInstance(UserTask userTask, boolean sequential, String completionCondition) {
        if (userTask.getLoopCharacteristics() != null) {
            return;
        }
        MultiInstanceLoopCharacteristics mi = new MultiInstanceLoopCharacteristics();
        mi.setSequential(sequential);
        mi.setInputDataItem(COLLECTION_EXPRESSION);
        mi.setElementVariable(ASSIGNEE_VARIABLE);
        mi.setCompletionCondition(completionCondition);
        userTask.setLoopCharacteristics(mi);
        userTask.setAssignee("${" + ASSIGNEE_VARIABLE + "}");
    }

    private String completionByPassRate(BigDecimal passRate) {
        BigDecimal rate = passRate == null ? BigDecimal.ONE : passRate;
        return "${candidateResolver.isCountersignCompleted(execution, " + rate.toPlainString() + ")}";
    }

}
