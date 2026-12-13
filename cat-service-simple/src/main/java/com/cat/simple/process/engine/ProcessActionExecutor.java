package com.cat.simple.process.engine;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.engine.back.BackResult;
import com.cat.simple.process.engine.bpmn.BpmnModelGetter;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessHookContext;
import com.cat.simple.process.engine.hook.ProcessLifecycleHook;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.enums.ProcessStatusEnum;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.dto.ProcessStartDTO;
import com.cat.simple.process.model.dto.ProcessTaskBackDTO;
import com.cat.simple.process.model.dto.ProcessTaskClaimDTO;
import com.cat.simple.process.model.dto.ProcessTaskPassDTO;
import com.cat.simple.process.model.dto.ProcessTaskRejectDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.service.ProcessFormService;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 流程运行态核心动作事务执行器（统一编排校验、前置/后置钩子、Flowable 执行与操作记录）
 * <p>
 * 替代旧版基于 {@code autowireBean} 字段注入的 {@code CommandBus + XxxCommand}，
 * 全链路构造器注入，无状态单例，支持同步返回与纯 Mockito L1 单测。
 * </p>
 */
@Component
@RequiredArgsConstructor
public class ProcessActionExecutor {

    private final ObjectProvider<RuntimeService> runtimeServiceProvider;
    private final ObjectProvider<TaskService> taskServiceProvider;
    private final ObjectProvider<List<ProcessLifecycleHook>> lifecycleHooksProvider;
    private final ProcessInstanceMapper processInstanceMapper;
    private final ProcessGuard guard;
    private final HandleInfoRecorder recorder;
    private final FlowableFacade flowableFacade;
    private final BpmnModelGetter bpmnModelGetter;
    private final CandidateResolver candidateResolver;
    private final BackEngine backEngine;
    private final ProcessCodeGenerator codeGenerator;
    private final ProcessFormService processFormService;

    /**
     * 同步发起流程（支持新建直接发起或由已有草稿转发起），返回最新业务流程实例
     */
    @Transactional(rollbackFor = Exception.class)
    public ProcessInstanceDO start(ProcessStartDTO dto, String userId) {
        LocalDateTime now = LocalDateTime.now();
        ProcessDefinitionDO definition;
        ProcessInstanceDO instance;

        if (dto.getId() != null) {
            instance = guard.assertOwnedDraft(dto.getId(), userId);
            // 草稿转发起严格沿用草稿自身绑定的定义与版本，防止定义或版本漂移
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

        ProcessHookContext hookCtx = new ProcessHookContext(
                HandleTypeEnum.APPLY, instance, null, userId, null, dto);
        dispatchHooks(hook -> hook.beforeStart(hookCtx));

        // 写入全局表单（带起始节点权限过滤上下文）
        StartEvent startEvent = flowableFacade.getStartEvent(definition.getProcessKey(), instance.getProcessDefinitionVersion());
        processFormService.saveGlobalFormData(
                instance.getId(),
                definition.getId(),
                instance.getProcessDefinitionVersion(),
                startEvent.getId(),
                dto.getGlobalFormData(),
                userId);

        // 统一校验并组装下一跳 CHOOSE* 节点选人变量
        List<UserTask> nextUserTasks = flowableFacade.findStartNextUserTasks(
                definition.getProcessKey(), instance.getProcessDefinitionVersion());
        Map<String, Object> variables = candidateResolver.resolveAndValidateChooseVariables(
                nextUserTasks, dto.getNodeCandidateUsersChoose());

        // 精确按目标版本对应的 Flowable ProcessDefinitionId 启动，杜绝草稿版本漂移
        ProcessDefinition deployedDef = bpmnModelGetter.getDeployedDefinition(
                definition.getProcessKey(), instance.getProcessDefinitionVersion());
        ProcessInstance flowableInstance = requireRuntimeService().startProcessInstanceById(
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

        // 记录发起申请动作
        recorder.recordApply(instance, userId);

        // 若流程启动后立刻结束（无人工节点），兜底更新为已完成
        boolean stillRunning = requireRuntimeService().createProcessInstanceQuery()
                .processInstanceId(instance.getProcessInstanceId())
                .singleResult() != null;
        if (!stillRunning) {
            instance.setProcessStatus(ProcessStatusEnum.COMPLETED.getStatus());
            processInstanceMapper.update(Wrappers.<ProcessInstanceDO>lambdaUpdate()
                    .eq(ProcessInstanceDO::getId, instance.getId())
                    .set(ProcessInstanceDO::getProcessStatus, ProcessStatusEnum.COMPLETED.getStatus())
                    .set(ProcessInstanceDO::getUpdateTime, LocalDateTime.now()));
        } else {
            // 若唯一当前任务为特殊发起人节点 applyNode，发起时自动通过流向下一审批节点
            autoCompleteApplyNodeIfPresent(instance, userId);
        }

        ProcessHookContext afterCtx = new ProcessHookContext(
                HandleTypeEnum.APPLY, instance, null, userId, null, dto);
        dispatchHooks(hook -> hook.afterStart(afterCtx));
        return instance;
    }

    /**
     * 认领待办任务
     */
    @Transactional(rollbackFor = Exception.class)
    public void claim(ProcessTaskClaimDTO dto, String userId) {
        TaskExecutionContext ctx = guard.resolveCandidateTaskContext(dto.getTaskId(), userId);
        ProcessHookContext hookCtx = new ProcessHookContext(
                HandleTypeEnum.CLAIM, ctx.instance(), dto.getTaskId(), userId, dto.getRemark(), dto);
        dispatchHooks(hook -> hook.beforeClaim(hookCtx));

        requireTaskService().claim(ctx.task().getId(), userId);
        recorder.recordTaskHandle(ctx.instance(), ctx.task(), ctx.round(), userId, HandleTypeEnum.CLAIM, dto.getRemark(), null);

        dispatchHooks(hook -> hook.afterClaim(hookCtx));
    }

    /**
     * 审批通过任务
     */
    @Transactional(rollbackFor = Exception.class)
    public void pass(ProcessTaskPassDTO dto, String userId) {
        TaskExecutionContext ctx = guard.resolveAssigneeTaskContext(dto.getTaskId(), userId);
        ProcessInstanceDO instance = ctx.instance();
        Task task = ctx.task();
        ProcessDefinitionDO definition = guard.assertDefinitionNotPureDraft(instance.getProcessDefinitionId());

        ProcessHookContext hookCtx = new ProcessHookContext(
                HandleTypeEnum.PASS, instance, task.getId(), userId, dto.getRemark(), dto);
        dispatchHooks(hook -> hook.beforePass(hookCtx));

        if (dto.getGlobalFormData() != null && !dto.getGlobalFormData().isEmpty()) {
            processFormService.saveGlobalFormData(
                    instance.getId(),
                    definition.getId(),
                    instance.getProcessDefinitionVersion(),
                    task.getTaskDefinitionKey(),
                    dto.getGlobalFormData(),
                    userId);
        }

        List<UserTask> nextUserTasks = flowableFacade.findNextUserTasks(
                definition.getProcessKey(), instance.getProcessDefinitionVersion(), task.getTaskDefinitionKey());
        Map<String, Object> variables = candidateResolver.resolveAndValidateChooseVariables(
                nextUserTasks, dto.getNodeCandidateUsersChoose());

        requireTaskService().complete(task.getId(), variables);
        recorder.recordTaskHandle(instance, task, ctx.round(), userId, HandleTypeEnum.PASS, dto.getRemark(), null);

        dispatchHooks(hook -> hook.afterPass(hookCtx));
    }

    /**
     * 系统免审自动通过（由 {@code ApprovalTaskCreateListener} 在事务提交后以独立新事务触发）
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void autoPass(String taskId) {
        TaskExecutionContext ctx = guard.resolveSystemTaskContext(taskId);
        Task task = ctx.task();
        requireTaskService().complete(taskId);
        recorder.recordTaskHandle(
                ctx.instance(),
                task,
                ctx.round(),
                task.getAssignee(),
                HandleTypeEnum.AUTO_PASS,
                HandleTypeEnum.AUTO_PASS.getName() + "（审批人与申请人相同）",
                null);
    }

    /**
     * 拒绝任务并终止流程实例
     */
    @Transactional(rollbackFor = Exception.class)
    public void reject(ProcessTaskRejectDTO dto, String userId) {
        TaskExecutionContext ctx = guard.resolveAssigneeTaskContext(dto.getTaskId(), userId);
        ProcessInstanceDO instance = ctx.instance();
        Task task = ctx.task();

        ProcessHookContext hookCtx = new ProcessHookContext(
                HandleTypeEnum.REJECT, instance, task.getId(), userId, dto.getRemark(), dto);
        dispatchHooks(hook -> hook.beforeReject(hookCtx));

        String reason = StringUtils.hasText(dto.getRemark()) ? dto.getRemark() : HandleTypeEnum.REJECT.getName();
        requireRuntimeService().deleteProcessInstance(instance.getProcessInstanceId(), reason);
        recorder.recordTaskHandle(instance, task, ctx.round(), userId, HandleTypeEnum.REJECT, reason, null);

        dispatchHooks(hook -> hook.afterReject(hookCtx));
    }

    /**
     * 驳回/退回任务到目标节点
     */
    @Transactional(rollbackFor = Exception.class)
    public void back(ProcessTaskBackDTO dto, String userId) {
        TaskExecutionContext ctx = guard.resolveAssigneeTaskContext(dto.getTaskId(), userId);
        ProcessInstanceDO instance = ctx.instance();
        Task task = ctx.task();

        ProcessHookContext hookCtx = new ProcessHookContext(
                HandleTypeEnum.BACK, instance, task.getId(), userId, dto.getRemark(), dto);
        dispatchHooks(hook -> hook.beforeBack(hookCtx));

        BackResult backResult = backEngine.back(task, dto.getTargetNodeId());
        recorder.recordBack(
                instance, task, ctx.round(), userId, dto.getRemark(),
                backResult.targetNodeId(), backResult.targetNodeName());

        dispatchHooks(hook -> hook.afterBack(hookCtx));
    }

    private void autoCompleteApplyNodeIfPresent(ProcessInstanceDO instance, String userId) {
        List<Task> tasks = requireTaskService().createTaskQuery()
                .processInstanceId(instance.getProcessInstanceId())
                .list();
        if (tasks.size() == 1 && ProcessConstants.SPECIAL_NODE_APPLY.equals(tasks.get(0).getTaskDefinitionKey())) {
            Task applyTask = tasks.get(0);
            Integer round = guard.resolveTaskRound(applyTask);
            recorder.recordTaskHandle(
                    instance, applyTask, round, userId, HandleTypeEnum.PASS, "发起申请自动通过申请人节点", null);
            requireTaskService().complete(applyTask.getId());
        }
    }

    private void dispatchHooks(Consumer<ProcessLifecycleHook> action) {
        List<ProcessLifecycleHook> hooks = lifecycleHooksProvider.getIfAvailable();
        if (CollectionUtils.isEmpty(hooks)) {
            return;
        }
        for (ProcessLifecycleHook hook : hooks) {
            if (hook != null) {
                action.accept(hook);
            }
        }
    }

    private RuntimeService requireRuntimeService() {
        RuntimeService service = runtimeServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 运行时服务未启用");
        }
        return service;
    }

    private TaskService requireTaskService() {
        TaskService service = taskServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        return service;
    }

}
