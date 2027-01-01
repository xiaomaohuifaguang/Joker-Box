package com.cat.simple.process.engine.action.handler;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.ProcessCodeGenerator;
import com.cat.simple.process.engine.action.ProcessActionHandler;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.approval.TaskAssigneeScopeResolver;
import com.cat.simple.process.engine.bpmn.BpmnModelGetter;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.hook.ProcessHookContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.engine.recorder.ProcessCcRecorder;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.enums.ProcessStatusEnum;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.dto.ProcessStartDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.service.ProcessFormService;
import com.cat.simple.system.model.vo.UserSelectorVO;
import lombok.RequiredArgsConstructor;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 发起流程处理器（支持新建直接发起或由已有草稿转发起，精确按目标版本启动）
 */
@Component
@RequiredArgsConstructor
public class StartProcessHandler implements ProcessActionHandler<ProcessStartDTO, ProcessInstanceDO> {

    private final ObjectProvider<RuntimeService> runtimeServiceProvider;
    private final ObjectProvider<TaskService> taskServiceProvider;
    private final ProcessInstanceMapper processInstanceMapper;
    private final ProcessGuard guard;
    private final HandleInfoRecorder recorder;
    private final ProcessHookDispatcher hookDispatcher;
    private final FlowableFacade flowableFacade;
    private final BpmnModelGetter bpmnModelGetter;
    private final CandidateResolver candidateResolver;
    private final TaskAssigneeScopeResolver scopeResolver;
    private final ProcessCcRecorder ccRecorder;
    private final ProcessCodeGenerator codeGenerator;
    private final ProcessFormService processFormService;

    @Override
    public Class<ProcessStartDTO> requestType() {
        return ProcessStartDTO.class;
    }

    @Override
    public HandleTypeEnum handleType() {
        return HandleTypeEnum.APPLY;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProcessInstanceDO execute(ProcessStartDTO dto, String userId) {
        LocalDateTime now = LocalDateTime.now();
        ProcessDefinitionDO definition;
        ProcessInstanceDO instance;

        if (dto.getId() != null) {
            instance = guard.assertOwnedDraft(dto.getId(), userId);
            definition = guard.assertDefinitionPublished(
                    instance.getProcessDefinitionId(), instance.getProcessDefinitionVersion());
            instance.setTitle(dto.getTitle())
                    .setCode(codeGenerator.generate())
                    .setUpdateTime(now);
            processInstanceMapper.updateById(instance);
        } else {
            definition = guard.assertDefinitionPublished(dto.getProcessDefinitionId(), null);
            instance = new ProcessInstanceDO()
                    .setProcessDefinitionId(definition.getId())
                    .setProcessDefinitionVersion(definition.getVersion())
                    .setTitle(dto.getTitle())
                    .setCode(codeGenerator.generate())
                    .setProcessStatus(ProcessStatusEnum.DRAFT.getStatus())
                    .setCreateBy(userId)
                    .setCreateTime(now)
                    .setUpdateTime(now);
            processInstanceMapper.insert(instance);
        }

        ProcessHookContext beforeCtx = new ProcessHookContext(
                HandleTypeEnum.APPLY, instance, null, userId, null, dto);
        hookDispatcher.before(beforeCtx);

        StartEvent startEvent = flowableFacade.getStartEvent(definition.getProcessKey(), instance.getProcessDefinitionVersion());
        // 发起手动抄送在推进引擎前完成强校验（快速失败）
        List<UserSelectorVO> startCcTargets = CollectionUtils.isEmpty(dto.getCcUserIds())
                ? List.of()
                : scopeResolver.validateAndResolveStartCopyTargets(
                        ApprovalContext.StartCopyConfig.from(startEvent), dto.getCcUserIds(), userId);

        processFormService.saveGlobalFormData(
                instance.getId(),
                definition.getId(),
                instance.getProcessDefinitionVersion(),
                startEvent.getId(),
                dto.getGlobalFormData(),
                userId);

        List<UserTask> nextUserTasks = flowableFacade.findStartNextUserTasks(
                definition.getProcessKey(), instance.getProcessDefinitionVersion());
        Map<String, Object> variables = candidateResolver.resolveAndValidateChooseVariables(
                nextUserTasks, dto.getNodeCandidateUsersChoose());

        // 发起申请与发起抄送先于引擎推进落库，确保下游同步 ccNode 的时间线与收件箱顺序严格正确（异常由外层事务整体回滚）
        recorder.recordApply(instance, userId);
        if (!startCcTargets.isEmpty()) {
            String startNodeName = StringUtils.hasText(startEvent.getName()) ? startEvent.getName() : "发起申请";
            Map<String, Object> ccExtra = ccRecorder.upsertInboxAndBuildExtra(
                    instance.getId(), startEvent.getId(), startNodeName,
                    ProcessConstants.CC_SOURCE_MANUAL, userId, dto.getCcRemark(), startCcTargets);
            recorder.recordNodeCopy(instance.getId(), startEvent.getId(), startNodeName,
                    1, userId, dto.getCcRemark(), ccExtra);
        }

        RuntimeService runtimeService = requireRuntimeService();
        ProcessDefinition deployedDef = bpmnModelGetter.getDeployedDefinition(
                definition.getProcessKey(), instance.getProcessDefinitionVersion());
        ProcessInstance flowableInstance = runtimeService.startProcessInstanceById(
                deployedDef.getId(), String.valueOf(instance.getId()), variables);

        instance.setProcessInstanceId(flowableInstance.getProcessInstanceId())
                .setProcessStatus(ProcessStatusEnum.ACTIVE.getStatus())
                .setUpdateTime(now);
        processInstanceMapper.update(Wrappers.<ProcessInstanceDO>lambdaUpdate()
                .eq(ProcessInstanceDO::getId, instance.getId())
                .set(ProcessInstanceDO::getTitle, instance.getTitle())
                .set(ProcessInstanceDO::getCode, instance.getCode())
                .set(ProcessInstanceDO::getProcessInstanceId, instance.getProcessInstanceId())
                .set(ProcessInstanceDO::getProcessStatus, ProcessStatusEnum.ACTIVE.getStatus())
                .set(ProcessInstanceDO::getUpdateTime, now));

        boolean stillRunning = runtimeService.createProcessInstanceQuery()
                .processInstanceId(instance.getProcessInstanceId())
                .singleResult() != null;
        if (!stillRunning) {
            instance.setProcessStatus(ProcessStatusEnum.COMPLETED.getStatus());
            processInstanceMapper.update(Wrappers.<ProcessInstanceDO>lambdaUpdate()
                    .eq(ProcessInstanceDO::getId, instance.getId())
                    .set(ProcessInstanceDO::getProcessStatus, ProcessStatusEnum.COMPLETED.getStatus())
                    .set(ProcessInstanceDO::getUpdateTime, LocalDateTime.now()));
        } else {
            autoCompleteApplyNodeIfPresent(instance, userId);
        }

        ProcessHookContext afterCtx = new ProcessHookContext(
                HandleTypeEnum.APPLY, instance, null, userId, null, dto);
        hookDispatcher.after(afterCtx);
        return instance;
    }

    private void autoCompleteApplyNodeIfPresent(ProcessInstanceDO instance, String userId) {
        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (taskService == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        List<Task> tasks = taskService.createTaskQuery()
                .processInstanceId(instance.getProcessInstanceId())
                .list();
        if (tasks.size() == 1 && ProcessConstants.SPECIAL_NODE_APPLY.equals(tasks.get(0).getTaskDefinitionKey())) {
            Task applyTask = tasks.get(0);
            Integer round = guard.resolveTaskRound(applyTask);
            recorder.recordTaskHandle(
                    instance, applyTask, round, userId, HandleTypeEnum.PASS, "发起申请自动通过申请人节点", null);
            taskService.complete(applyTask.getId());
        }
    }

    private RuntimeService requireRuntimeService() {
        RuntimeService service = runtimeServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 运行时服务未启用");
        }
        return service;
    }

}
