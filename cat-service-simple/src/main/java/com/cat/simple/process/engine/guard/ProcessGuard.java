package com.cat.simple.process.engine.guard;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.enums.ProcessStatusEnum;
import com.cat.simple.process.mapper.ProcessDefinitionMapper;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.impl.persistence.entity.ExecutionEntity;
import org.flowable.engine.runtime.Execution;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 流程状态与权限守卫：集中断言实例状态、任务归属、定义发布态与节点审批轮次
 */
@Component
@RequiredArgsConstructor
public class ProcessGuard {

    private final ProcessInstanceMapper processInstanceMapper;
    private final ProcessDefinitionMapper processDefinitionMapper;
    private final ObjectProvider<TaskService> taskServiceProvider;
    private final ObjectProvider<RuntimeService> runtimeServiceProvider;

    /**
     * 按任务 ID 校验当前用户办理人权限并反向绑定活跃业务流程实例（从源头杜绝跨实例越权）
     */
    public TaskExecutionContext resolveAssigneeTaskContext(String taskId, String userId) {
        Task task = requireTaskService().createTaskQuery()
                .taskId(taskId)
                .taskAssignee(userId)
                .singleResult();
        if (task == null) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, "当前用户无该任务的办理权限或任务不存在");
        }
        return bindActiveInstanceAndRound(task);
    }

    /**
     * 按任务 ID 校验当前用户候选人认领权限并反向绑定活跃业务流程实例
     */
    public TaskExecutionContext resolveCandidateTaskContext(String taskId, String userId) {
        Task task = requireTaskService().createTaskQuery()
                .taskId(taskId)
                .taskCandidateUser(userId)
                .singleResult();
        if (task == null) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, "当前用户无该任务的认领权限或任务已被认领");
        }
        return bindActiveInstanceAndRound(task);
    }

    /**
     * 免登录态解析任务上下文（仅供 autoApproveIfSelf 事务提交后自动通过调用）
     */
    public TaskExecutionContext resolveSystemTaskContext(String taskId) {
        Task task = requireTaskService().createTaskQuery()
                .taskId(taskId)
                .singleResult();
        if (task == null) {
            throw new BaseBusinessException("任务不存在或已办结: " + taskId);
        }
        ProcessInstanceDO instance = findInstanceByFlowableIdOrBusinessKey(task.getProcessInstanceId());
        if (instance == null) {
            throw new BaseBusinessException("业务流程实例不存在: " + task.getProcessInstanceId());
        }
        return new TaskExecutionContext(instance, task, resolveTaskRound(task));
    }

    /**
     * 断言流程实例存在且处于草稿状态，并校验当前用户为草稿创建人
     */
    public ProcessInstanceDO assertOwnedDraft(Integer instanceId, String userId) {
        ProcessInstanceDO instance = processInstanceMapper.selectById(instanceId);
        if (instance == null) {
            throw new BaseBusinessException("草稿不存在: " + instanceId);
        }
        if (!ProcessStatusEnum.DRAFT.getStatus().equals(instance.getProcessStatus())) {
            throw new BaseBusinessException("该流程实例非草稿状态，无法操作");
        }
        if (!userId.equals(instance.getCreateBy())) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, "无权操作他人草稿");
        }
        return instance;
    }

    /**
     * 断言流程定义存在且处于已发布状态（支持校验指定历史发布版本）
     */
    public ProcessDefinitionDO assertDefinitionPublished(Integer definitionId, String version) {
        if (definitionId == null) {
            throw new BaseBusinessException("流程定义 ID 不能为空");
        }
        ProcessDefinitionDO definition;
        if (StringUtils.hasText(version)) {
            if (ProcessConstants.VERSION_DRAFT.equals(version)) {
                throw new BaseBusinessException("草稿版本流程定义不允许发起流程");
            }
            definition = processDefinitionMapper.selectByIdWithVersion(definitionId, version);
        } else {
            definition = processDefinitionMapper.selectById(definitionId);
        }
        if (definition == null) {
            throw new BaseBusinessException("流程定义不存在或指定版本不存在");
        }
        if (!ProcessConstants.DEF_STATUS_PUBLISHED.equals(definition.getStatus())) {
            throw new BaseBusinessException("流程定义未发布或已停用，无法发起流程");
        }
        if (ProcessConstants.VERSION_DRAFT.equals(definition.getVersion()) || !StringUtils.hasText(definition.getVersion())) {
            throw new BaseBusinessException("流程定义尚无已发布版本");
        }
        return definition;
    }

    /**
     * 断言流程定义存在且不是纯草稿定义（审批通过/运行中实例允许兼容后续已停用的旧定义）
     */
    public ProcessDefinitionDO assertDefinitionNotPureDraft(Integer definitionId) {
        ProcessDefinitionDO definition = processDefinitionMapper.selectById(definitionId);
        if (definition == null) {
            throw new BaseBusinessException("流程定义不存在: " + definitionId);
        }
        if (ProcessConstants.DEF_STATUS_DRAFT.equals(definition.getStatus())
                && ProcessConstants.VERSION_DRAFT.equals(definition.getVersion())) {
            throw new BaseBusinessException("流程定义尚未发布: " + definitionId);
        }
        return definition;
    }

    /**
     * 按 Flowable 流程实例 ID 查找业务流程实例
     */
    public ProcessInstanceDO selectByFlowableId(String flowableProcessInstanceId) {
        if (!StringUtils.hasText(flowableProcessInstanceId)) {
            return null;
        }
        return processInstanceMapper.selectOne(Wrappers.<ProcessInstanceDO>lambdaQuery()
                .eq(ProcessInstanceDO::getProcessInstanceId, flowableProcessInstanceId)
                .last("LIMIT 1"));
    }

    /**
     * 读取当前任务所属节点的审批轮次（兼容单实例与多实例根执行）
     */
    public Integer resolveTaskRound(Task task) {
        RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (task == null || runtimeService == null || taskService == null) {
            return 1;
        }
        String keyId = task.getExecutionId();
        Execution execution = runtimeService.createExecutionQuery()
                .executionId(task.getExecutionId())
                .singleResult();
        if (execution != null && execution.getParentId() != null) {
            Execution parent = runtimeService.createExecutionQuery()
                    .executionId(execution.getParentId())
                    .singleResult();
            if (parent instanceof ExecutionEntity parentEntity && parentEntity.isMultiInstanceRoot()) {
                keyId = parent.getId();
            }
        }
        String varName = ProcessConstants.VAR_ROUND_PREFIX + keyId + "_" + task.getTaskDefinitionKey();
        Object value = taskService.getVariable(task.getId(), varName);
        if (value instanceof Integer round) {
            return round;
        }
        Object fallback = taskService.getVariable(task.getId(), ProcessConstants.VAR_ROUND_PREFIX + task.getTaskDefinitionKey());
        return fallback instanceof Integer round ? round : 1;
    }

    private TaskExecutionContext bindActiveInstanceAndRound(Task task) {
        ProcessInstanceDO instance = findInstanceByFlowableIdOrBusinessKey(task.getProcessInstanceId());
        if (instance == null) {
            throw new BaseBusinessException("未找到该任务关联的业务流程实例");
        }
        if (!ProcessStatusEnum.ACTIVE.getStatus().equals(instance.getProcessStatus())) {
            throw new BaseBusinessException("流程实例非审批中状态，无法办理任务");
        }
        return new TaskExecutionContext(instance, task, resolveTaskRound(task));
    }

    private ProcessInstanceDO findInstanceByFlowableIdOrBusinessKey(String flowableProcessInstanceId) {
        ProcessInstanceDO instance = selectByFlowableId(flowableProcessInstanceId);
        if (instance != null) {
            return instance;
        }
        RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
        if (runtimeService == null || !StringUtils.hasText(flowableProcessInstanceId)) {
            return null;
        }
        ProcessInstance rt = runtimeService.createProcessInstanceQuery()
                .processInstanceId(flowableProcessInstanceId)
                .singleResult();
        if (rt == null || !StringUtils.hasText(rt.getBusinessKey())) {
            return null;
        }
        try {
            return processInstanceMapper.selectById(Integer.valueOf(rt.getBusinessKey()));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private TaskService requireTaskService() {
        TaskService service = taskServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        return service;
    }

}
