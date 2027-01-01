package com.cat.simple.process.engine.delegate;

import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.engine.recorder.ProcessCcRecorder;
import com.cat.simple.process.enums.ExtensionElementEnum;
import com.cat.simple.process.mapper.ProcessHandleInfoMapper;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.ServiceTask;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * 自动抄送节点（{@code ccNode}）内部 Flowable 委托执行器
 * <p>
 * 仅由 {@code BpmnModelBuilder} 在编译 {@code ccNode} 时自动绑定为 {@code ${processCcDelegate}}，
 * 不暴露给普通服务任务的委托下拉白名单。同步无阻塞执行，落库抄送收件箱并追加审批轨迹。
 * </p>
 */
@Slf4j
@Component(ProcessConstants.DELEGATE_PROCESS_CC)
@RequiredArgsConstructor
public class ProcessCcDelegate implements JavaDelegate {

    private final CandidateResolver candidateResolver;
    private final ProcessGuard guard;
    private final ProcessHandleInfoMapper processHandleInfoMapper;
    private final ProcessCcRecorder ccRecorder;
    private final HandleInfoRecorder handleInfoRecorder;

    @Override
    public void execute(DelegateExecution execution) {
        FlowElement element = execution.getCurrentFlowElement();
        if (!(element instanceof ServiceTask serviceTask)) {
            log.warn("ProcessCcDelegate 绑定节点非 ServiceTask: activityId={}", execution.getCurrentActivityId());
            return;
        }
        List<String> ccUsers = ApprovalContext.readExtensionCsv(serviceTask, ExtensionElementEnum.CC_USERS);
        List<String> ccRoles = ApprovalContext.readExtensionCsv(serviceTask, ExtensionElementEnum.CC_ROLES);
        List<String> ccDepts = ApprovalContext.readExtensionCsv(serviceTask, ExtensionElementEnum.CC_DEPTS);
        List<UserSelectorVO> targets = candidateResolver.resolveCandidatePool(ccUsers, ccRoles, ccDepts);
        if (CollectionUtils.isEmpty(targets)) {
            log.warn("自动抄送节点解析结果为空，跳过抄送: nodeId={}, procInstId={}",
                    serviceTask.getId(), execution.getProcessInstanceId());
            return;
        }

        Integer instanceId = resolveBusinessInstanceId(execution);
        if (instanceId == null) {
            log.warn("无法解析业务流程实例 ID，跳过自动抄送: nodeId={}, procInstId={}",
                    serviceTask.getId(), execution.getProcessInstanceId());
            return;
        }

        String nodeId = serviceTask.getId();
        String nodeName = StringUtils.hasText(serviceTask.getName()) ? serviceTask.getName() : "自动抄送";
        Integer maxRound = processHandleInfoMapper.selectMaxRound(instanceId, nodeId);
        int round = maxRound == null ? 1 : maxRound + 1;

        Map<String, Object> extra = ccRecorder.upsertInboxAndBuildExtra(
                instanceId, nodeId, nodeName, ProcessConstants.CC_SOURCE_AUTO, null, null, targets);
        handleInfoRecorder.recordNodeCopy(instanceId, nodeId, nodeName, round, null, null, extra);
    }

    private Integer resolveBusinessInstanceId(DelegateExecution execution) {
        String businessKey = execution.getProcessInstanceBusinessKey();
        if (StringUtils.hasText(businessKey)) {
            try {
                return Integer.valueOf(businessKey.trim());
            } catch (NumberFormatException ignored) {
                log.warn("非法流程 businessKey={}", businessKey);
            }
        }
        ProcessInstanceDO instance = guard.selectByFlowableId(execution.getProcessInstanceId());
        return instance == null ? null : instance.getId();
    }

}
