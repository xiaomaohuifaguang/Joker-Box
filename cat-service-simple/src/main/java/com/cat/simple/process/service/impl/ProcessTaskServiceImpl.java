package com.cat.simple.process.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.ProcessActionDispatcher;
import com.cat.simple.process.engine.approval.AddSignState;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.TaskAssigneeScopeResolver;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.enums.ApprovalTaskTabEnum;
import com.cat.simple.process.enums.ProcessCategoryEnum;
import com.cat.simple.process.mapper.ProcessCcMapper;
import com.cat.simple.process.mapper.ProcessTaskMapper;
import com.cat.simple.process.model.convert.ProcessConvert;
import com.cat.simple.process.model.dto.ApprovalTaskQueryDTO;
import com.cat.simple.process.model.dto.ProcessQueryBaseDTO;
import com.cat.simple.process.model.dto.ProcessTaskAddSignDTO;
import com.cat.simple.process.model.dto.ProcessTaskBackDTO;
import com.cat.simple.process.model.dto.ProcessTaskClaimDTO;
import com.cat.simple.process.model.dto.ProcessTaskCopyDTO;
import com.cat.simple.process.model.dto.ProcessTaskDelegateDTO;
import com.cat.simple.process.model.dto.ProcessTaskPassDTO;
import com.cat.simple.process.model.dto.ProcessTaskRejectDTO;
import com.cat.simple.process.model.dto.ProcessTaskResolveDelegateDTO;
import com.cat.simple.process.model.dto.ProcessTaskTransferDTO;
import com.cat.simple.process.model.entity.ProcessTaskRow;
import com.cat.simple.process.model.vo.ApprovalTaskCountsVO;
import com.cat.simple.process.model.vo.BackConfigVO;
import com.cat.simple.process.model.vo.BackTargetNodeVO;
import com.cat.simple.process.model.vo.ProcessTaskVO;
import com.cat.simple.process.service.ProcessTaskService;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程运行时任务查询与办理服务实现
 */
@Service
@RequiredArgsConstructor
public class ProcessTaskServiceImpl implements ProcessTaskService {

    private final ProcessActionDispatcher actionDispatcher;
    private final ProcessGuard guard;
    private final FlowableFacade flowableFacade;
    private final TaskAssigneeScopeResolver scopeResolver;
    private final BackEngine backEngine;
    private final ProcessTaskMapper processTaskMapper;
    private final ProcessCcMapper processCcMapper;
    private final ProcessUserNameHelper userNameHelper;
    private final PermissionService permissionService;

    @Override
    public PageResult<ProcessTaskVO> queryApplicationTaskPage(ProcessQueryBaseDTO query) {
        if (query == null) {
            throw new BaseBusinessException("流程分类不能为空");
        }
        ProcessCategoryEnum category = requireCategoryAccess(query.getProcessCategory(), false);
        query.setProcessCategory(category.getCode());
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        IPage<ProcessTaskRow> mpPage = processTaskMapper.selectApplyPendingTaskPage(
                PageUtils.toPage(query), query, currentUserId);
        return toTaskPageResult(mpPage);
    }

    @Override
    public PageResult<ProcessTaskVO> queryApprovalTaskPage(ApprovalTaskQueryDTO query) {
        if (query == null) {
            throw new BaseBusinessException("流程分类不能为空");
        }
        ProcessCategoryEnum category = requireCategoryAccess(query.getProcessCategory(), true);
        query.setProcessCategory(category.getCode());
        ApprovalTaskTabEnum tab = ApprovalTaskTabEnum.requireOrDefault(query.getTab(), ApprovalTaskTabEnum.TODO);
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        IPage<ProcessTaskRow> mpPage = switch (tab) {
            case TODO -> processTaskMapper.selectApprovalTodoTaskPage(PageUtils.toPage(query), query, currentUserId);
            case TO_CLAIM -> processTaskMapper.selectApprovalToClaimTaskPage(PageUtils.toPage(query), query, currentUserId);
            case DELEGATED -> processTaskMapper.selectApprovalDelegatedTaskPage(PageUtils.toPage(query), query, currentUserId);
        };
        return toTaskPageResult(mpPage);
    }

    @Override
    public ApprovalTaskCountsVO getApprovalCounts(String processCategory) {
        ProcessCategoryEnum category = requireCategoryAccess(processCategory, true);
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        long todo = processTaskMapper.countApprovalTodoTasks(category.getCode(), currentUserId);
        long toClaim = processTaskMapper.countApprovalToClaimTasks(category.getCode(), currentUserId);
        long delegated = processTaskMapper.countApprovalDelegatedTasks(category.getCode(), currentUserId);
        long unreadCc = processCcMapper.countUnreadCc(category.getCode(), currentUserId);
        return new ApprovalTaskCountsVO(todo, toClaim, delegated, unreadCc);
    }

    @Override
    public List<UserSelectorVO> getActionCandidates(String taskId, String action) {
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        TaskExecutionContext ctx = guard.resolveAssigneeTaskContext(taskId, currentUserId);
        ApprovalContext approvalCtx = flowableFacade.getApprovalContext(ctx.task());
        return scopeResolver.listActionCandidates(ctx.task(), approvalCtx, action, currentUserId);
    }

    @Override
    public void claim(ProcessTaskClaimDTO dto) {
        actionDispatcher.dispatch(dto, String.valueOf(SecurityUtils.getUserId()));
    }

    @Override
    public void pass(ProcessTaskPassDTO dto) {
        actionDispatcher.dispatch(dto, String.valueOf(SecurityUtils.getUserId()));
    }

    @Override
    public void reject(ProcessTaskRejectDTO dto) {
        actionDispatcher.dispatch(dto, String.valueOf(SecurityUtils.getUserId()));
    }

    @Override
    public void back(ProcessTaskBackDTO dto) {
        actionDispatcher.dispatch(dto, String.valueOf(SecurityUtils.getUserId()));
    }

    @Override
    public void transfer(ProcessTaskTransferDTO dto) {
        actionDispatcher.dispatch(dto, String.valueOf(SecurityUtils.getUserId()));
    }

    @Override
    public void delegate(ProcessTaskDelegateDTO dto) {
        actionDispatcher.dispatch(dto, String.valueOf(SecurityUtils.getUserId()));
    }

    @Override
    public void resolveDelegate(ProcessTaskResolveDelegateDTO dto) {
        actionDispatcher.dispatch(dto, String.valueOf(SecurityUtils.getUserId()));
    }

    @Override
    public void copy(ProcessTaskCopyDTO dto) {
        actionDispatcher.dispatch(dto, String.valueOf(SecurityUtils.getUserId()));
    }

    @Override
    public void addSign(ProcessTaskAddSignDTO dto) {
        actionDispatcher.dispatch(dto, String.valueOf(SecurityUtils.getUserId()));
    }

    @Override
    public List<BackTargetNodeVO> getAvailableBackTargets(String taskId) {
        return backEngine.getAvailableBackTargets(taskId);
    }

    @Override
    public BackConfigVO getBackConfig(String taskId) {
        return backEngine.buildBackConfig(taskId);
    }

    private ProcessCategoryEnum requireCategoryAccess(String rawCategory, boolean approvalCenter) {
        ProcessCategoryEnum category = ProcessCategoryEnum.require(rawCategory);
        String code = approvalCenter ? category.approvalPermissionCode() : category.applicationPermissionCode();
        if (!permissionService.hasCode(code)) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, "无权访问该流程分类: " + category.getName());
        }
        return category;
    }

    private PageResult<ProcessTaskVO> toTaskPageResult(IPage<ProcessTaskRow> mpPage) {
        List<ProcessTaskRow> rows = mpPage.getRecords();
        List<ProcessTaskVO> records = ProcessConvert.INSTANCE.toTaskVOList(rows);
        if (!records.isEmpty()) {
            Set<String> userIds = new LinkedHashSet<>();
            for (int i = 0; i < records.size(); i++) {
                ProcessTaskVO vo = records.get(i);
                AddSignState addSignState = AddSignState.fromJson(rows.get(i).getAddSignStateJson());
                if (addSignState != null) {
                    vo.setAddSignType(addSignState.mode())
                            .setAddSignFromUserId(addSignState.fromUserId());
                }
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
            }
            Map<String, String> nameMap = userNameHelper.resolveUserNames(userIds);
            for (ProcessTaskVO vo : records) {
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
                vo.setProcessCategoryName(ProcessCategoryEnum.nameOf(vo.getProcessCategory()));
            }
        }
        return PageResult.of(records, mpPage.getTotal(), mpPage.getCurrent(), mpPage.getSize());
    }

}
