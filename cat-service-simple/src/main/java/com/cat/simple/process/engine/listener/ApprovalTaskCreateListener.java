package com.cat.simple.process.engine.listener;

import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.simple.process.engine.action.handler.AutoPassTaskHandler;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidateResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.RepositoryService;
import org.flowable.task.service.delegate.DelegateTask;
import org.flowable.task.service.delegate.TaskListener;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 审批任务创建监听器（Bean 名 {@code approvalTaskCreateListener}）
 * <p>
 * 负责在节点配置 {@code autoApproveIfSelf=1} 且办理人与申请人一致时，
 * 通过 {@link TransactionUtils#afterCommit(Runnable)} 在当前事务提交后自动触发免审通过。
 * </p>
 */
@Slf4j
@Component("approvalTaskCreateListener")
@RequiredArgsConstructor
public class ApprovalTaskCreateListener implements TaskListener {

    private final ObjectProvider<RepositoryService> repositoryServiceProvider;
    private final CandidateResolver candidateResolver;
    private final ObjectProvider<AutoPassTaskHandler> autoPassTaskHandlerProvider;

    @Override
    public void notify(DelegateTask delegateTask) {
        UserTask userTask = lookupUserTask(delegateTask);
        if (userTask == null) {
            return;
        }
        ApprovalContext ctx = ApprovalContext.from(userTask);
        if (ctx == null || !ctx.isAutoApproveIfSelfEnabled()) {
            return;
        }
        String assignee = delegateTask.getAssignee();
        if (!StringUtils.hasText(assignee)) {
            return;
        }
        String applicant = candidateResolver.findApplicant(delegateTask.getProcessInstanceId());
        if (!assignee.equals(applicant)) {
            return;
        }
        String taskId = delegateTask.getId();
        log.info("[自动通过] 命中 autoApproveIfSelf, taskId={}, assignee={}", taskId, assignee);
        TransactionUtils.afterCommit(() -> {
            try {
                AutoPassTaskHandler handler = autoPassTaskHandlerProvider.getIfAvailable();
                if (handler != null) {
                    handler.execute(taskId);
                }
            } catch (Exception e) {
                log.error("[自动通过] 执行失败, taskId={}, 任务保持待办状态", taskId, e);
            }
        });
    }

    private UserTask lookupUserTask(DelegateTask delegateTask) {
        RepositoryService repositoryService = repositoryServiceProvider.getIfAvailable();
        if (repositoryService == null) {
            return null;
        }
        BpmnModel model = repositoryService.getBpmnModel(delegateTask.getProcessDefinitionId());
        if (model == null) {
            return null;
        }
        return model.getFlowElement(delegateTask.getTaskDefinitionKey()) instanceof UserTask ut ? ut : null;
    }

}
