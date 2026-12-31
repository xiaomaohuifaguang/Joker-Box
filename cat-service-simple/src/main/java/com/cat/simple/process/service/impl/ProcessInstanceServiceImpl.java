package com.cat.simple.process.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.ProcessActionDispatcher;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.enums.ApplicationInstanceTabEnum;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.enums.ProcessCategoryEnum;
import com.cat.simple.process.enums.ProcessStatusEnum;
import com.cat.simple.process.mapper.ProcessDefinitionMapper;
import com.cat.simple.process.mapper.ProcessHandleInfoMapper;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.mapper.ProcessTaskMapper;
import com.cat.simple.process.model.convert.ProcessConvert;
import com.cat.simple.process.model.dto.ApplicationInstanceQueryDTO;
import com.cat.simple.process.model.dto.ProcessDraftSaveDTO;
import com.cat.simple.process.model.dto.ProcessQueryBaseDTO;
import com.cat.simple.process.model.dto.ProcessStartDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessHandleInfoDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.model.entity.ProcessInstanceRow;
import com.cat.simple.process.model.entity.ProcessStatusCountRow;
import com.cat.simple.process.model.vo.ApplicationCountsVO;
import com.cat.simple.process.model.vo.PendingDirectReturnVO;
import com.cat.simple.process.model.vo.ProcessHandleInfoVO;
import com.cat.simple.process.model.vo.ProcessInstanceDetailVO;
import com.cat.simple.process.model.vo.ProcessInstanceVO;
import com.cat.simple.process.model.vo.ProcessTrackVO;
import com.cat.simple.process.service.ProcessFormService;
import com.cat.simple.process.service.ProcessInstanceService;
import com.cat.simple.system.service.PermissionService;
import lombok.RequiredArgsConstructor;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.engine.TaskService;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程实例生命周期与实例级查询服务实现
 */
@Service
@RequiredArgsConstructor
public class ProcessInstanceServiceImpl implements ProcessInstanceService {

    private final ProcessActionDispatcher actionDispatcher;
    private final ProcessGuard guard;
    private final ProcessInstanceMapper processInstanceMapper;
    private final ProcessTaskMapper processTaskMapper;
    private final ProcessDefinitionMapper processDefinitionMapper;
    private final ProcessHandleInfoMapper processHandleInfoMapper;
    private final FlowableFacade flowableFacade;
    private final BackEngine backEngine;
    private final ProcessFormService processFormService;
    private final ProcessUserNameHelper userNameHelper;
    private final PermissionService permissionService;
    private final ObjectProvider<TaskService> taskServiceProvider;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProcessInstanceVO saveDraft(ProcessDraftSaveDTO dto) {
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        LocalDateTime now = LocalDateTime.now();

        if (dto.getId() != null) {
            ProcessInstanceDO existing = guard.assertOwnedDraft(dto.getId(), currentUserId);
            ProcessDefinitionDO definition = processDefinitionMapper.selectById(existing.getProcessDefinitionId());
            if (definition == null) {
                throw new BaseBusinessException("流程定义不存在: " + existing.getProcessDefinitionId());
            }
            requireCategoryAccess(definition.getProcessCategory(), false);

            processInstanceMapper.update(Wrappers.<ProcessInstanceDO>lambdaUpdate()
                    .eq(ProcessInstanceDO::getId, existing.getId())
                    .set(ProcessInstanceDO::getTitle, dto.getTitle())
                    .set(ProcessInstanceDO::getUpdateTime, now));
            existing.setTitle(dto.getTitle()).setUpdateTime(now);
            processFormService.saveGlobalFormData(
                    existing.getId(),
                    existing.getProcessDefinitionId(),
                    existing.getProcessDefinitionVersion(),
                    null,
                    dto.getGlobalFormData(),
                    currentUserId);
            return ProcessConvert.INSTANCE.toInstanceVO(existing)
                    .setProcessDefinitionName(definition.getProcessName())
                    .setProcessCategory(definition.getProcessCategory())
                    .setProcessCategoryName(ProcessCategoryEnum.nameOf(definition.getProcessCategory()));
        }

        ProcessDefinitionDO definition = guard.assertDefinitionPublished(dto.getProcessDefinitionId(), null);
        requireCategoryAccess(definition.getProcessCategory(), false);
        ProcessInstanceDO instance = new ProcessInstanceDO()
                .setProcessDefinitionId(definition.getId())
                .setProcessDefinitionVersion(definition.getVersion())
                .setTitle(dto.getTitle())
                .setProcessStatus(ProcessStatusEnum.DRAFT.getStatus())
                .setCreateBy(currentUserId)
                .setCreateTime(now)
                .setUpdateTime(now);
        processInstanceMapper.insert(instance);

        processFormService.saveGlobalFormData(
                instance.getId(),
                definition.getId(),
                definition.getVersion(),
                null,
                dto.getGlobalFormData(),
                currentUserId);
        return ProcessConvert.INSTANCE.toInstanceVO(instance)
                .setProcessDefinitionName(definition.getProcessName())
                .setProcessCategory(definition.getProcessCategory())
                .setProcessCategoryName(ProcessCategoryEnum.nameOf(definition.getProcessCategory()));
    }

    @Override
    public ProcessInstanceVO start(ProcessStartDTO dto) {
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        ProcessDefinitionDO definition;
        if (dto.getId() != null) {
            ProcessInstanceDO draft = guard.assertOwnedDraft(dto.getId(), currentUserId);
            definition = guard.assertDefinitionPublished(
                    draft.getProcessDefinitionId(), draft.getProcessDefinitionVersion());
        } else {
            definition = guard.assertDefinitionPublished(dto.getProcessDefinitionId(), null);
        }
        requireCategoryAccess(definition.getProcessCategory(), false);

        ProcessInstanceDO started = actionDispatcher.dispatch(dto, currentUserId);
        ProcessInstanceVO vo = ProcessConvert.INSTANCE.toInstanceVO(started)
                .setProcessDefinitionName(definition.getProcessName())
                .setProcessCategory(definition.getProcessCategory())
                .setProcessCategoryName(ProcessCategoryEnum.nameOf(definition.getProcessCategory()));
        Map<String, String> nameMap = userNameHelper.resolveUserNames(List.of(currentUserId));
        vo.setCreateByName(nameMap.getOrDefault(currentUserId, currentUserId));
        return vo;
    }

    @Override
    public PageResult<ProcessInstanceVO> queryApplicationPage(ApplicationInstanceQueryDTO query) {
        if (query == null) {
            throw new BaseBusinessException("流程分类不能为空");
        }
        ProcessCategoryEnum category = requireCategoryAccess(query.getProcessCategory(), false);
        query.setProcessCategory(category.getCode());
        ApplicationInstanceTabEnum tab = ApplicationInstanceTabEnum.requireOrDefault(
                query.getTab(), ApplicationInstanceTabEnum.ALL);
        String lockedStatus = switch (tab) {
            case DRAFT -> ProcessStatusEnum.DRAFT.getStatus();
            case RUNNING -> ProcessStatusEnum.ACTIVE.getStatus();
            case ALL -> null;
        };
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        IPage<ProcessInstanceRow> mpPage = processInstanceMapper.selectMyStartedPage(
                PageUtils.toPage(query), query, lockedStatus, currentUserId);
        return toInstancePageResult(mpPage);
    }

    @Override
    public ApplicationCountsVO getApplicationCounts(String processCategory) {
        ProcessCategoryEnum category = requireCategoryAccess(processCategory, false);
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        long draft = 0L;
        long running = 0L;
        List<ProcessStatusCountRow> rows = processInstanceMapper.countMyStartedByStatus(category.getCode(), currentUserId);
        if (!CollectionUtils.isEmpty(rows)) {
            for (ProcessStatusCountRow row : rows) {
                if (row == null) {
                    continue;
                }
                if (ProcessStatusEnum.DRAFT.getStatus().equals(row.getProcessStatus())) {
                    draft = row.getCount();
                } else if (ProcessStatusEnum.ACTIVE.getStatus().equals(row.getProcessStatus())) {
                    running = row.getCount();
                }
            }
        }
        long pendingResubmit = processTaskMapper.countApplyPendingTasks(category.getCode(), currentUserId);
        return new ApplicationCountsVO(pendingResubmit, draft, running);
    }

    @Override
    public PageResult<ProcessInstanceVO> queryApprovalDonePage(ProcessQueryBaseDTO query) {
        if (query == null) {
            throw new BaseBusinessException("流程分类不能为空");
        }
        ProcessCategoryEnum category = requireCategoryAccess(query.getProcessCategory(), true);
        query.setProcessCategory(category.getCode());
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        IPage<ProcessInstanceRow> mpPage = processInstanceMapper.selectApprovalDonePage(
                PageUtils.toPage(query), query, currentUserId);
        return toInstancePageResult(mpPage);
    }

    @Override
    public ProcessInstanceDetailVO info(Integer id, String taskId) {
        ProcessInstanceRow row = processInstanceMapper.selectInstanceById(id);
        if (row == null) {
            throw new BaseBusinessException("流程实例不存在: " + id);
        }
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        assertCanViewInstance(row, currentUserId);

        ProcessInstanceDetailVO vo = ProcessConvert.INSTANCE.toInstanceDetailVO(row);
        vo.setProcessCategoryName(ProcessCategoryEnum.nameOf(row.getProcessCategory()));
        Map<String, String> creatorNameMap = userNameHelper.resolveUserNames(
                row.getCreateBy() == null ? List.of() : List.of(row.getCreateBy()));
        vo.setCreateByName(creatorNameMap.getOrDefault(row.getCreateBy(), row.getCreateBy()));

        ProcessDefinitionDO definition = processDefinitionMapper.selectByIdWithVersion(
                row.getProcessDefinitionId(), row.getProcessDefinitionVersion());
        if (definition == null) {
            definition = processDefinitionMapper.selectById(row.getProcessDefinitionId());
        }

        if (StringUtils.hasText(taskId)) {
            fillTaskDetail(vo, row, definition, taskId, currentUserId);
        } else if (ProcessStatusEnum.DRAFT.getStatus().equals(row.getProcessStatus())) {
            fillDraftDetail(vo, row, definition);
        } else {
            vo.setTaskForm(processFormService.renderTaskForm(row.getId(), null));
            vo.setProcessTrack(buildProcessTrack(row));
        }
        return vo;
    }

    /* ========== 私有辅助方法 ========== */

    private ProcessCategoryEnum requireCategoryAccess(String rawCategory, boolean approvalCenter) {
        ProcessCategoryEnum category = ProcessCategoryEnum.require(rawCategory);
        String code = approvalCenter ? category.approvalPermissionCode() : category.applicationPermissionCode();
        if (!permissionService.hasCode(code)) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, "无权访问该流程分类: " + category.getName());
        }
        return category;
    }

    private PageResult<ProcessInstanceVO> toInstancePageResult(IPage<ProcessInstanceRow> mpPage) {
        List<ProcessInstanceVO> records = ProcessConvert.INSTANCE.toInstanceVOList(mpPage.getRecords());
        if (!records.isEmpty()) {
            List<String> creatorIds = records.stream().map(ProcessInstanceVO::getCreateBy).toList();
            Map<String, String> nameMap = userNameHelper.resolveUserNames(creatorIds);
            for (ProcessInstanceVO vo : records) {
                vo.setCreateByName(nameMap.getOrDefault(vo.getCreateBy(), vo.getCreateBy()));
                vo.setProcessCategoryName(ProcessCategoryEnum.nameOf(vo.getProcessCategory()));
            }
        }
        return PageResult.of(records, mpPage.getTotal(), mpPage.getCurrent(), mpPage.getSize());
    }

    /**
     * 校验实例查看权限：仅发起人 / 当前待办或候选人 / 历史参与人 / 管理员可查看
     */
    private void assertCanViewInstance(ProcessInstanceRow row, String currentUserId) {
        if (SecurityUtils.isAdmin() || currentUserId.equals(row.getCreateBy())) {
            return;
        }
        if (ProcessStatusEnum.DRAFT.getStatus().equals(row.getProcessStatus())) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, "无权查看他人草稿");
        }
        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (taskService != null && StringUtils.hasText(row.getProcessInstanceId())) {
            long involvedActiveCount = taskService.createTaskQuery()
                    .processInstanceId(row.getProcessInstanceId())
                    .taskCandidateOrAssigned(currentUserId)
                    .count();
            if (involvedActiveCount > 0) {
                return;
            }
        }
        long historyCount = processHandleInfoMapper.selectCount(Wrappers.<ProcessHandleInfoDO>lambdaQuery()
                .eq(ProcessHandleInfoDO::getProcessInstanceId, row.getId())
                .eq(ProcessHandleInfoDO::getHandleUser, currentUserId));
        if (historyCount > 0) {
            return;
        }
        throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, "无权查看该流程实例");
    }

    private void fillTaskDetail(ProcessInstanceDetailVO vo,
                                ProcessInstanceRow row,
                                ProcessDefinitionDO definition,
                                String taskId,
                                String currentUserId) {
        TaskService taskService = requireTaskService();
        Task task = taskService.createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new BaseBusinessException("任务不存在或已办结: " + taskId);
        }
        if (!task.getProcessInstanceId().equals(row.getProcessInstanceId())) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, "任务与当前流程实例不匹配");
        }

        boolean isAssignee = currentUserId.equals(task.getAssignee());
        boolean isCandidate = taskService.createTaskQuery()
                .taskId(taskId)
                .taskCandidateUser(currentUserId)
                .singleResult() != null;
        if (isAssignee || isCandidate) {
            vo.setTaskId(taskId);
            vo.setTaskName(task.getName());
            ApprovalContext approvalCtx = flowableFacade.getApprovalContext(task);
            if (approvalCtx != null) {
                vo.setButtonActions(approvalCtx.actionButtons());
                if (approvalCtx.actionButtons().contains(HandleTypeEnum.BACK.getCode())) {
                    vo.setBackConfig(backEngine.buildBackConfig(task));
                }
            }
            vo.setPendingDirectReturn(backEngine.getPendingDirectReturn(task));
        }

        vo.setTaskForm(processFormService.renderTaskForm(row.getId(), task.getTaskDefinitionKey()));
        PendingDirectReturnVO pendingDirectReturn = vo.getPendingDirectReturn();
        if (pendingDirectReturn != null && !pendingDirectReturn.isGatewayGuardEnabled()) {
            // 未开启网关防绕过时提交必然直返，无需展示原下一跳选人框
            vo.setNextUserTaskInfos(List.of());
        } else if (definition != null) {
            vo.setNextUserTaskInfos(flowableFacade.findNextUserTaskInfos(
                    definition.getProcessKey(), row.getProcessDefinitionVersion(), task.getTaskDefinitionKey()));
        }
        ProcessTrackVO track = buildProcessTrack(row);
        track.setCurrentNodeId(task.getTaskDefinitionKey());
        vo.setProcessTrack(track);
    }

    private void fillDraftDetail(ProcessInstanceDetailVO vo, ProcessInstanceRow row, ProcessDefinitionDO definition) {
        if (definition == null) {
            return;
        }
        StartEvent startEvent = flowableFacade.getStartEvent(
                definition.getProcessKey(), row.getProcessDefinitionVersion());
        vo.setTaskForm(processFormService.renderTaskForm(row.getId(), startEvent.getId()));
        vo.setNextUserTaskInfos(flowableFacade.findStartNextUserTaskInfos(
                definition.getProcessKey(), row.getProcessDefinitionVersion()));
    }

    private ProcessTrackVO buildProcessTrack(ProcessInstanceRow row) {
        ProcessTrackVO track = flowableFacade.getProcessTrack(row.getProcessInstanceId());
        List<ProcessHandleInfoDO> historyEntities = processHandleInfoMapper.selectByProcessInstanceId(row.getId());
        List<ProcessHandleInfoVO> records = new ArrayList<>(ProcessConvert.INSTANCE.toHandleInfoVOList(historyEntities));

        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (taskService != null && StringUtils.hasText(row.getProcessInstanceId())) {
            List<Task> activeTasks = taskService.createTaskQuery()
                    .processInstanceId(row.getProcessInstanceId())
                    .list();
            for (Task task : activeTasks) {
                ProcessHandleInfoVO pending = new ProcessHandleInfoVO()
                        .setTaskId(task.getId())
                        .setTaskName(task.getName())
                        .setTaskDefinitionKey(task.getTaskDefinitionKey())
                        .setRound(guard.resolveTaskRound(task));
                if (!StringUtils.hasText(task.getAssignee())) {
                    pending.setHandleType("to_claim");
                } else {
                    pending.setHandleUser(task.getAssignee());
                    pending.setHandleType("to_do");
                }
                records.add(pending);
            }
        }

        // 统一批量回填所有处理人与当前待办人昵称（零 N+1，零 NPE）
        if (!CollectionUtils.isEmpty(records)) {
            Set<String> userIds = new LinkedHashSet<>();
            for (ProcessHandleInfoVO r : records) {
                if (StringUtils.hasText(r.getHandleUser())) {
                    userIds.add(r.getHandleUser());
                }
            }
            Map<String, String> nameMap = userNameHelper.resolveUserNames(userIds);
            for (ProcessHandleInfoVO r : records) {
                if (StringUtils.hasText(r.getHandleUser())) {
                    r.setHandleUserName(nameMap.getOrDefault(r.getHandleUser(), r.getHandleUser()));
                }
            }
        }
        track.setProcessHandleInfoList(records);
        return track;
    }

    private TaskService requireTaskService() {
        TaskService service = taskServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        return service;
    }

}
