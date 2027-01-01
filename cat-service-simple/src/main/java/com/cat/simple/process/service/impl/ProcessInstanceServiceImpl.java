package com.cat.simple.process.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.ProcessActionDispatcher;
import com.cat.simple.process.engine.approval.AddSignState;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.enums.ApplicationInstanceTabEnum;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.enums.ProcessCategoryEnum;
import com.cat.simple.process.enums.ProcessStatusEnum;
import com.cat.simple.process.mapper.ProcessCcMapper;
import com.cat.simple.process.mapper.ProcessDefinitionMapper;
import com.cat.simple.process.mapper.ProcessHandleInfoMapper;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.mapper.ProcessTaskMapper;
import com.cat.simple.process.model.convert.ProcessConvert;
import com.cat.simple.process.model.dto.ApplicationInstanceQueryDTO;
import com.cat.simple.process.model.dto.ProcessCcQueryDTO;
import com.cat.simple.process.model.dto.ProcessCcReadAllDTO;
import com.cat.simple.process.model.dto.ProcessCcReadDTO;
import com.cat.simple.process.model.dto.ProcessDraftSaveDTO;
import com.cat.simple.process.model.dto.ProcessQueryBaseDTO;
import com.cat.simple.process.model.dto.ProcessStartDTO;
import com.cat.simple.process.model.entity.ProcessCcRow;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessHandleInfoDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.model.entity.ProcessInstanceRow;
import com.cat.simple.process.model.entity.ProcessStatusCountRow;
import com.cat.simple.process.model.vo.ApplicationCountsVO;
import com.cat.simple.process.model.vo.PendingDirectReturnVO;
import com.cat.simple.process.model.vo.ProcessCcVO;
import com.cat.simple.process.model.vo.ProcessHandleInfoVO;
import com.cat.simple.process.model.vo.ProcessInstanceDetailVO;
import com.cat.simple.process.model.vo.ProcessInstanceVO;
import com.cat.simple.process.model.vo.ProcessTrackVO;
import com.cat.simple.process.service.ProcessFormService;
import com.cat.simple.process.service.ProcessInstanceService;
import com.cat.simple.system.service.PermissionService;
import lombok.RequiredArgsConstructor;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricActivityInstance;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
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
    private final ProcessCcMapper processCcMapper;
    private final FlowableFacade flowableFacade;
    private final CandidateResolver candidateResolver;
    private final BackEngine backEngine;
    private final ProcessFormService processFormService;
    private final ProcessUserNameHelper userNameHelper;
    private final PermissionService permissionService;
    private final ObjectProvider<TaskService> taskServiceProvider;
    private final ObjectProvider<RuntimeService> runtimeServiceProvider;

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
    public PageResult<ProcessCcVO> queryApprovalCcPage(ProcessCcQueryDTO query) {
        if (query == null) {
            throw new BaseBusinessException("流程分类不能为空");
        }
        ProcessCategoryEnum category = requireCategoryAccess(query.getProcessCategory(), true);
        query.setProcessCategory(category.getCode());
        if (StringUtils.hasText(query.getReadStatus())) {
            String trimmed = query.getReadStatus().trim();
            if (!ProcessConstants.CC_READ_UNREAD.equals(trimmed)
                    && !ProcessConstants.CC_READ_READ.equals(trimmed)) {
                throw new BaseBusinessException("阅读状态参数不合法: " + query.getReadStatus());
            }
            query.setReadStatus(trimmed);
        } else {
            query.setReadStatus(null);
        }
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        IPage<ProcessCcRow> mpPage = processCcMapper.selectCcPage(PageUtils.toPage(query), query, currentUserId);
        List<ProcessCcVO> records = ProcessConvert.INSTANCE.toCcVOList(mpPage.getRecords());
        if (!records.isEmpty()) {
            Set<String> userIds = new LinkedHashSet<>();
            for (ProcessCcVO vo : records) {
                if (StringUtils.hasText(vo.getCreateBy())) {
                    userIds.add(vo.getCreateBy());
                }
                if (StringUtils.hasText(vo.getLastFromUserId())) {
                    userIds.add(vo.getLastFromUserId());
                }
            }
            Map<String, String> nameMap = userNameHelper.resolveUserNames(userIds);
            for (ProcessCcVO vo : records) {
                if (StringUtils.hasText(vo.getCreateBy())) {
                    vo.setCreateByName(nameMap.getOrDefault(vo.getCreateBy(), vo.getCreateBy()));
                }
                if (StringUtils.hasText(vo.getLastFromUserId())) {
                    vo.setLastFromUserName(nameMap.getOrDefault(vo.getLastFromUserId(), vo.getLastFromUserId()));
                }
                vo.setProcessCategoryName(ProcessCategoryEnum.nameOf(vo.getProcessCategory()));
            }
        }
        return PageResult.of(records, mpPage.getTotal(), mpPage.getCurrent(), mpPage.getSize());
    }

    @Override
    public void markCcRead(ProcessCcReadDTO dto) {
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        processCcMapper.markRead(dto.getInstanceId(), currentUserId, LocalDateTime.now());
    }

    @Override
    public void markAllCcRead(ProcessCcReadAllDTO dto) {
        ProcessCategoryEnum category = requireCategoryAccess(dto.getProcessCategory(), true);
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        processCcMapper.markAllRead(category.getCode(), currentUserId, LocalDateTime.now());
    }

    @Override
    public ProcessInstanceDetailVO info(Integer id, String taskId) {
        ProcessInstanceRow row = processInstanceMapper.selectInstanceById(id);
        if (row == null) {
            throw new BaseBusinessException("流程实例不存在: " + id);
        }
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        boolean isDraft = ProcessStatusEnum.DRAFT.getStatus().equals(row.getProcessStatus());
        boolean isActive = ProcessStatusEnum.ACTIVE.getStatus().equals(row.getProcessStatus());

        // 运行中实例单次查出全部活跃任务，供权限校验、taskId 定位、退回配置与轨迹渲染共用（已完结/草稿跳过）
        List<Task> activeTasks = loadActiveTasks(row.getProcessInstanceId(), isActive);
        List<ProcessHandleInfoDO> historyEntities = assertCanViewInstanceAndLoadHistory(row, currentUserId, activeTasks);

        ProcessInstanceDetailVO vo = ProcessConvert.INSTANCE.toInstanceDetailVO(row);
        vo.setProcessCategoryName(ProcessCategoryEnum.nameOf(row.getProcessCategory()));

        if (StringUtils.hasText(taskId)) {
            List<HistoricActivityInstance> historicActivities = flowableFacade.listHistoricActivities(row.getProcessInstanceId());
            Map<String, Object> processVariables = loadProcessVariables(row.getProcessInstanceId(), isActive);
            fillTaskDetail(vo, row, taskId, currentUserId, activeTasks, historicActivities, processVariables, historyEntities);
        } else if (isDraft) {
            fillDraftDetail(vo, row);
        } else {
            vo.setTaskForm(processFormService.renderTaskForm(
                    row.getId(), row.getProcessDefinitionId(), row.getProcessDefinitionVersion(), null));
            List<HistoricActivityInstance> historicActivities = flowableFacade.listHistoricActivities(row.getProcessInstanceId());
            Map<String, Object> processVariables = loadProcessVariables(row.getProcessInstanceId(), isActive);
            vo.setProcessTrack(buildProcessTrack(row, historicActivities, historyEntities, activeTasks, processVariables));
        }

        // 全详情页所有用户展示名合并为单次批量轻量查询（createBy + owner + assignee + 全部轨迹记录）
        fillDetailUserNames(vo);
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
     * 校验实例查看权限：仅发起人 / 当前待办或候选人 / 历史参与人 / 管理员可查看；
     * 若命中历史参与人路径则返回已加载的历史记录列表，供后续轨迹渲染直接复用（避免先 COUNT 再 SELECT）
     */
    private List<ProcessHandleInfoDO> assertCanViewInstanceAndLoadHistory(ProcessInstanceRow row,
                                                                          String currentUserId,
                                                                          List<Task> activeTasks) {
        if (SecurityUtils.isAdmin() || currentUserId.equals(row.getCreateBy())) {
            return null;
        }
        if (ProcessStatusEnum.DRAFT.getStatus().equals(row.getProcessStatus())) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, "无权查看他人草稿");
        }
        boolean hasUnassignedActive = false;
        for (Task active : activeTasks) {
            if (currentUserId.equals(active.getAssignee())) {
                return null;
            }
            if (!StringUtils.hasText(active.getAssignee())) {
                hasUnassignedActive = true;
            }
        }
        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (hasUnassignedActive && taskService != null && StringUtils.hasText(row.getProcessInstanceId())) {
            long candidateCount = taskService.createTaskQuery()
                    .processInstanceId(row.getProcessInstanceId())
                    .taskCandidateUser(currentUserId)
                    .count();
            if (candidateCount > 0) {
                return null;
            }
        }
        List<ProcessHandleInfoDO> history = processHandleInfoMapper.selectByProcessInstanceId(row.getId());
        boolean participated = history.stream().anyMatch(h -> currentUserId.equals(h.getHandleUser()));
        if (participated || processCcMapper.existsByInstanceAndUser(row.getId(), currentUserId)) {
            return history;
        }
        throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, "无权查看该流程实例");
    }

    private void fillTaskDetail(ProcessInstanceDetailVO vo,
                                ProcessInstanceRow row,
                                String taskId,
                                String currentUserId,
                                List<Task> activeTasks,
                                List<HistoricActivityInstance> historicActivities,
                                Map<String, Object> processVariables,
                                List<ProcessHandleInfoDO> preloadedHistory) {
        TaskService taskService = requireTaskService();
        Task task = activeTasks.stream()
                .filter(t -> taskId.equals(t.getId()))
                .findFirst()
                .orElseGet(() -> taskService.createTaskQuery().taskId(taskId).singleResult());
        if (task == null) {
            throw new BaseBusinessException("任务不存在或已办结: " + taskId);
        }
        if (!task.getProcessInstanceId().equals(row.getProcessInstanceId())) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, "任务与当前流程实例不匹配");
        }

        // 只要定位到任务即填充委派、当前办理人及临时加签状态（展示名在 info 末尾统一单次批量回填）
        if (task.getDelegationState() != null) {
            vo.setDelegationState(task.getDelegationState().name());
        }
        vo.setOwner(task.getOwner());
        vo.setAssignee(task.getAssignee());

        AddSignState addSignState = guard.getTaskAddSignState(taskId);
        if (addSignState != null) {
            vo.setAddSignType(addSignState.mode())
                    .setAddSignFromUserId(addSignState.fromUserId())
                    .setAddSignPendingCount(addSignState.pendingCount());
        }

        boolean isAssignee = currentUserId.equals(task.getAssignee());
        // 已是当前办理人时直接跳过冗余的候选人 JOIN 查询
        boolean isCandidate = !isAssignee && taskService.createTaskQuery()
                .taskId(taskId)
                .taskCandidateUser(currentUserId)
                .singleResult() != null;
        boolean pendingDelegation = task.getDelegationState() == DelegationState.PENDING;

        ApprovalContext approvalCtx = null;
        if (isAssignee || isCandidate) {
            vo.setTaskId(taskId);
            vo.setTaskName(task.getName());
            if (isAssignee && pendingDelegation) {
                // 受托人办理 PENDING 委派任务：强制收口仅展示回复委派按钮，隐藏退回/转办/委派/加签与下一跳选人
                vo.setButtonActions(List.of(ProcessConstants.ACTION_BUTTON_RESOLVE_DELEGATE));
            } else if (addSignState != null) {
                // 临时前/后加签链：按钮与原节点取交集（pass + 原节点含 reject/copy 则保留），禁驳回/转办/委派/二次加签
                approvalCtx = flowableFacade.getApprovalContext(task);
                List<String> origButtons = approvalCtx == null ? List.of() : approvalCtx.actionButtons();
                List<String> restricted = new ArrayList<>(3);
                restricted.add(ProcessConstants.ACTION_BUTTON_PASS);
                if (origButtons.contains(ProcessConstants.ACTION_BUTTON_REJECT)) {
                    restricted.add(ProcessConstants.ACTION_BUTTON_REJECT);
                }
                if (origButtons.contains(ProcessConstants.ACTION_BUTTON_COPY)) {
                    restricted.add(ProcessConstants.ACTION_BUTTON_COPY);
                    vo.setCopyScope(approvalCtx.copyConfig().resolvedScope().getCode());
                }
                vo.setButtonActions(restricted);
                if (addSignState.isAfter() && !addSignState.hasPending()) {
                    vo.setPendingDirectReturn(backEngine.getPendingDirectReturn(task, processVariables));
                }
            } else {
                approvalCtx = flowableFacade.getApprovalContext(task);
                if (approvalCtx != null) {
                    List<String> buttons = approvalCtx.actionButtons();
                    vo.setButtonActions(buttons);
                    if (buttons.contains(HandleTypeEnum.BACK.getCode())) {
                        vo.setBackConfig(backEngine.buildBackConfig(task, activeTasks, historicActivities));
                    }
                    if (buttons.contains(ProcessConstants.ACTION_BUTTON_TRANSFER)) {
                        vo.setTransferScope(approvalCtx.transferConfig().resolvedScope().getCode());
                    }
                    if (buttons.contains(ProcessConstants.ACTION_BUTTON_DELEGATE)) {
                        vo.setDelegateScope(approvalCtx.delegateConfig().resolvedScope().getCode());
                    }
                    if (buttons.contains(ProcessConstants.ACTION_BUTTON_COPY)) {
                        vo.setCopyScope(approvalCtx.copyConfig().resolvedScope().getCode());
                    }
                    if (buttons.contains(ProcessConstants.ACTION_BUTTON_ADD_SIGN)) {
                        vo.setAddSignScope(approvalCtx.addSignConfig().resolvedScope().getCode());
                        vo.setAllowedAddSignTypes(approvalCtx.allowedAddSignTypes());
                    }
                }
                vo.setPendingDirectReturn(backEngine.getPendingDirectReturn(task, processVariables));
            }
        }

        vo.setTaskForm(processFormService.renderTaskForm(
                row.getId(), row.getProcessDefinitionId(), row.getProcessDefinitionVersion(), task.getTaskDefinitionKey()));

        boolean inBeforeAddSign = addSignState != null && addSignState.isBefore();
        boolean inMiddleOfAfterAddSign = addSignState != null && addSignState.isAfter() && addSignState.hasPending();
        PendingDirectReturnVO effectiveDirectReturn = vo.getPendingDirectReturn() != null
                ? vo.getPendingDirectReturn()
                : (inMiddleOfAfterAddSign ? backEngine.getPendingDirectReturn(task, processVariables) : null);
        if (!(isAssignee || isCandidate)
                || (isAssignee && pendingDelegation)
                || inBeforeAddSign
                || (effectiveDirectReturn != null && !effectiveDirectReturn.isGatewayGuardEnabled())) {
            // 只读查看、受托人回复委派、前加签或未开启网关防绕过时无需展示下一跳选人框
            vo.setNextUserTaskInfos(List.of());
        } else {
            boolean isLeavingVote = !inMiddleOfAfterAddSign
                    && candidateResolver.willLeaveNodeOnThisPass(task, approvalCtx, processVariables);
            String fallbackKey = StringUtils.hasText(task.getProcessDefinitionId()) ? null : resolveProcessKey(row);
            vo.setNextUserTaskInfos(flowableFacade.findTaskNextUserTaskInfos(
                    task.getProcessDefinitionId(), fallbackKey, row.getProcessDefinitionVersion(),
                    task.getTaskDefinitionKey(), isLeavingVote, processVariables));
        }

        ProcessTrackVO track = buildProcessTrack(row, historicActivities, preloadedHistory, activeTasks, processVariables);
        track.setCurrentNodeId(task.getTaskDefinitionKey());
        vo.setProcessTrack(track);
    }

    private void fillDraftDetail(ProcessInstanceDetailVO vo, ProcessInstanceRow row) {
        String processKey = resolveProcessKey(row);
        if (!StringUtils.hasText(processKey)) {
            return;
        }
        StartEvent startEvent = flowableFacade.getStartEvent(processKey, row.getProcessDefinitionVersion());
        ApprovalContext.StartCopyConfig startCopy = ApprovalContext.StartCopyConfig.from(startEvent);
        vo.setAllowCopy(startCopy.allowCopy());
        if (startCopy.allowCopy()) {
            vo.setCopyScope(startCopy.scopeConfig().resolvedScope().getCode());
        }
        vo.setTaskForm(processFormService.renderTaskForm(
                row.getId(), row.getProcessDefinitionId(), row.getProcessDefinitionVersion(), startEvent.getId()));
        vo.setNextUserTaskInfos(flowableFacade.findStartNextUserTaskInfos(
                processKey, row.getProcessDefinitionVersion()));
    }

    private ProcessTrackVO buildProcessTrack(ProcessInstanceRow row,
                                             List<HistoricActivityInstance> historicActivities,
                                             List<ProcessHandleInfoDO> preloadedHistory,
                                             List<Task> activeTasks,
                                             Map<String, Object> processVariables) {
        ProcessTrackVO track = flowableFacade.buildProcessTrack(historicActivities);
        List<ProcessHandleInfoDO> historyEntities = preloadedHistory != null
                ? preloadedHistory
                : processHandleInfoMapper.selectByProcessInstanceId(row.getId());
        List<ProcessHandleInfoVO> records = new ArrayList<>(ProcessConvert.INSTANCE.toHandleInfoVOList(historyEntities));

        for (Task task : activeTasks) {
            Integer round = processVariables != null
                    ? guard.resolveTaskRound(task, processVariables)
                    : guard.resolveTaskRound(task);
            ProcessHandleInfoVO pending = new ProcessHandleInfoVO()
                    .setTaskId(task.getId())
                    .setTaskName(task.getName())
                    .setTaskDefinitionKey(task.getTaskDefinitionKey())
                    .setRound(round);
            if (!StringUtils.hasText(task.getAssignee())) {
                pending.setHandleType("to_claim");
            } else {
                pending.setHandleUser(task.getAssignee());
                pending.setHandleType("to_do");
            }
            records.add(pending);
        }
        track.setProcessHandleInfoList(records);
        return track;
    }

    private void fillDetailUserNames(ProcessInstanceDetailVO vo) {
        Set<String> userIds = new LinkedHashSet<>();
        if (StringUtils.hasText(vo.getCreateBy())) {
            userIds.add(vo.getCreateBy());
        }
        if (StringUtils.hasText(vo.getOwner())) {
            userIds.add(vo.getOwner());
        }
        if (StringUtils.hasText(vo.getAssignee())) {
            userIds.add(vo.getAssignee());
        }
        if (StringUtils.hasText(vo.getAddSignFromUserId())) {
            userIds.add(vo.getAddSignFromUserId());
        }
        List<ProcessHandleInfoVO> records = vo.getProcessTrack() == null
                ? Collections.emptyList()
                : vo.getProcessTrack().getProcessHandleInfoList();
        if (!CollectionUtils.isEmpty(records)) {
            for (ProcessHandleInfoVO r : records) {
                if (StringUtils.hasText(r.getHandleUser())) {
                    userIds.add(r.getHandleUser());
                }
            }
        }
        if (userIds.isEmpty()) {
            return;
        }
        Map<String, String> nameMap = userNameHelper.resolveUserNames(userIds);
        if (StringUtils.hasText(vo.getCreateBy())) {
            vo.setCreateByName(nameMap.getOrDefault(vo.getCreateBy(), vo.getCreateBy()));
        }
        if (StringUtils.hasText(vo.getOwner())) {
            vo.setOwnerName(nameMap.getOrDefault(vo.getOwner(), vo.getOwner()));
        }
        if (StringUtils.hasText(vo.getAssignee())) {
            vo.setAssigneeName(nameMap.getOrDefault(vo.getAssignee(), vo.getAssignee()));
        }
        if (StringUtils.hasText(vo.getAddSignFromUserId())) {
            vo.setAddSignFromUserName(nameMap.getOrDefault(vo.getAddSignFromUserId(), vo.getAddSignFromUserId()));
        }
        if (!CollectionUtils.isEmpty(records)) {
            for (ProcessHandleInfoVO r : records) {
                if (StringUtils.hasText(r.getHandleUser())) {
                    r.setHandleUserName(nameMap.getOrDefault(r.getHandleUser(), r.getHandleUser()));
                }
            }
        }
    }

    private List<Task> loadActiveTasks(String flowableProcessInstanceId, boolean isActive) {
        if (!isActive || !StringUtils.hasText(flowableProcessInstanceId)) {
            return List.of();
        }
        TaskService taskService = taskServiceProvider.getIfAvailable();
        if (taskService == null) {
            return List.of();
        }
        List<Task> tasks = taskService.createTaskQuery()
                .processInstanceId(flowableProcessInstanceId)
                .list();
        return tasks == null ? List.of() : tasks;
    }

    private Map<String, Object> loadProcessVariables(String flowableProcessInstanceId, boolean isActive) {
        if (!isActive || !StringUtils.hasText(flowableProcessInstanceId) || runtimeServiceProvider == null) {
            return null;
        }
        RuntimeService runtimeService = runtimeServiceProvider.getIfAvailable();
        if (runtimeService == null) {
            return null;
        }
        Map<String, Object> vars = runtimeService.getVariables(flowableProcessInstanceId);
        return vars == null ? Collections.emptyMap() : vars;
    }

    private String resolveProcessKey(ProcessInstanceRow row) {
        if (StringUtils.hasText(row.getProcessKey())) {
            return row.getProcessKey();
        }
        ProcessDefinitionDO definition = processDefinitionMapper.selectById(row.getProcessDefinitionId());
        return definition == null ? null : definition.getProcessKey();
    }

    private TaskService requireTaskService() {
        TaskService service = taskServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 任务服务未启用");
        }
        return service;
    }

}
