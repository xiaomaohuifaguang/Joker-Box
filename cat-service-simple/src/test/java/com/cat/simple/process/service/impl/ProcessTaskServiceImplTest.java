package com.cat.simple.process.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.ProcessActionDispatcher;
import com.cat.simple.process.engine.approval.AddSignState;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.TaskAssigneeScopeResolver;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.mapper.ProcessCcMapper;
import com.cat.simple.process.mapper.ProcessTaskMapper;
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
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.model.entity.ProcessTaskRow;
import com.cat.simple.process.model.vo.ApprovalTaskCountsVO;
import com.cat.simple.process.model.vo.BackConfigVO;
import com.cat.simple.process.model.vo.BackTargetNodeVO;
import com.cat.simple.process.model.vo.ProcessTaskVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.PermissionService;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProcessTaskServiceImpl 单元测试")
class ProcessTaskServiceImplTest {

    @Mock private ProcessActionDispatcher actionDispatcher;
    @Mock private ProcessGuard guard;
    @Mock private FlowableFacade flowableFacade;
    @Mock private TaskAssigneeScopeResolver scopeResolver;
    @Mock private BackEngine backEngine;
    @Mock private ProcessTaskMapper processTaskMapper;
    @Mock private ProcessCcMapper processCcMapper;
    @Mock private ProcessUserNameHelper userNameHelper;
    @Mock private PermissionService permissionService;

    private ProcessTaskServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProcessTaskServiceImpl(
                actionDispatcher, guard, flowableFacade, scopeResolver, backEngine,
                processTaskMapper, processCcMapper, userNameHelper, permissionService);
        LoginUser user = new LoginUser().setUserId(10).setUsername("u10").setAdmin(false);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("queryApplicationTaskPage：校验申请中心分类权并映射 ProcessTaskVO（含 instanceId 与 taskCreateTime）")
    void queryApplicationTaskPageChecksPermissionAndMapsTaskVo() {
        when(permissionService.hasCode("process:application:default")).thenReturn(true);
        LocalDateTime taskTime = LocalDateTime.of(2026, 12, 31, 9, 30);
        Page<ProcessTaskRow> mpPage = new Page<>(1, 10, 1);
        mpPage.setRecords(List.of(new ProcessTaskRow()
                .setTaskId("t-100").setTaskName("申请人").setTaskDefinitionKey("applyNode")
                .setTaskCreateTime(taskTime).setInstanceId(55).setProcessCategory("default")
                .setTitle("请假单").setCreateBy("10")));
        when(processTaskMapper.selectApplyPendingTaskPage(any(), any(), eq("10"))).thenReturn(mpPage);
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "张三"));

        ProcessQueryBaseDTO query = new ProcessQueryBaseDTO().setProcessCategory("default");
        PageResult<ProcessTaskVO> page = service.queryApplicationTaskPage(query);
        assertEquals(1, page.getRecords().size());
        ProcessTaskVO vo = page.getRecords().get(0);
        assertEquals("t-100", vo.getTaskId());
        assertEquals(55, vo.getInstanceId());
        assertEquals(taskTime, vo.getTaskCreateTime());
        assertEquals("默认分类", vo.getProcessCategoryName());
        assertEquals("张三", vo.getCreateByName());

        when(permissionService.hasCode("process:application:oa")).thenReturn(false);
        ProcessQueryBaseDTO denied = new ProcessQueryBaseDTO().setProcessCategory("oa");
        BaseBusinessException ex = assertThrows(BaseBusinessException.class,
                () -> service.queryApplicationTaskPage(denied));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("queryApprovalTaskPage 与 getApprovalCounts：按 todo/to_claim/delegated 分发、批量回填姓名并拦截越权分类")
    void queryApprovalTasksAndCounts() {
        when(permissionService.hasCode("process:approval:oa")).thenReturn(true);
        Page<ProcessTaskRow> emptyPage = new Page<>(1, 10, 0);
        emptyPage.setRecords(List.of());
        Page<ProcessTaskRow> todoPage = new Page<>(1, 10, 1);
        todoPage.setRecords(List.of(new ProcessTaskRow()
                .setTaskId("t-todo-as").setInstanceId(77).setProcessCategory("oa")
                .setCreateBy("8").setAssignee("10")
                .setAddSignStateJson(new AddSignState("before", "15", List.of()).toJson())));
        when(processTaskMapper.selectApprovalTodoTaskPage(any(), any(), eq("10"))).thenReturn(todoPage);
        when(processTaskMapper.selectApprovalToClaimTaskPage(any(), any(), eq("10"))).thenReturn(emptyPage);

        Page<ProcessTaskRow> delegatedPage = new Page<>(1, 10, 1);
        delegatedPage.setRecords(List.of(new ProcessTaskRow()
                .setTaskId("t-del").setInstanceId(66).setProcessCategory("oa")
                .setCreateBy("8").setOwner("10").setAssignee("15").setDelegationState("PENDING")));
        when(processTaskMapper.selectApprovalDelegatedTaskPage(any(), any(), eq("10"))).thenReturn(delegatedPage);
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("8", "发起人", "10", "张三", "15", "王五"));

        // 缺省 tab 默认 todo，且自动解析 addSignStateJson 并批量回填加签发起人昵称
        ApprovalTaskQueryDTO todoQuery = new ApprovalTaskQueryDTO();
        todoQuery.setProcessCategory("oa");
        PageResult<ProcessTaskVO> todoResult = service.queryApprovalTaskPage(todoQuery);
        verify(processTaskMapper).selectApprovalTodoTaskPage(any(), any(), eq("10"));
        assertEquals("before", todoResult.getRecords().get(0).getAddSignType());
        assertEquals("15", todoResult.getRecords().get(0).getAddSignFromUserId());
        assertEquals("王五", todoResult.getRecords().get(0).getAddSignFromUserName());

        ApprovalTaskQueryDTO claimQuery = new ApprovalTaskQueryDTO().setTab("to_claim");
        claimQuery.setProcessCategory("oa");
        service.queryApprovalTaskPage(claimQuery);
        verify(processTaskMapper).selectApprovalToClaimTaskPage(any(), any(), eq("10"));

        ApprovalTaskQueryDTO delegatedQuery = new ApprovalTaskQueryDTO().setTab("delegated");
        delegatedQuery.setProcessCategory("oa");
        PageResult<ProcessTaskVO> delResult = service.queryApprovalTaskPage(delegatedQuery);
        assertEquals(1, delResult.getRecords().size());
        ProcessTaskVO delVo = delResult.getRecords().get(0);
        assertEquals("PENDING", delVo.getDelegationState());
        assertEquals("张三", delVo.getOwnerName());
        assertEquals("王五", delVo.getAssigneeName());
        assertEquals("发起人", delVo.getCreateByName());

        ApprovalTaskQueryDTO badTab = new ApprovalTaskQueryDTO().setTab("invalid");
        badTab.setProcessCategory("oa");
        assertThrows(BaseBusinessException.class, () -> service.queryApprovalTaskPage(badTab));

        when(processTaskMapper.countApprovalTodoTasks("oa", "10")).thenReturn(3L);
        when(processTaskMapper.countApprovalToClaimTasks("oa", "10")).thenReturn(4L);
        when(processTaskMapper.countApprovalDelegatedTasks("oa", "10")).thenReturn(2L);
        when(processCcMapper.countUnreadCc("oa", "10")).thenReturn(5L);
        ApprovalTaskCountsVO counts = service.getApprovalCounts("oa");
        assertEquals(3L, counts.getTodo());
        assertEquals(4L, counts.getToClaim());
        assertEquals(2L, counts.getDelegated());
        assertEquals(5L, counts.getUnreadCc());

        when(permissionService.hasCode("process:approval:default")).thenReturn(false);
        BaseBusinessException ex = assertThrows(BaseBusinessException.class,
                () -> service.getApprovalCounts("default"));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("任务动作、候选人查询与驳回配置查询正确委派给核心组件")
    void taskActionsAndBackQueriesDelegateCleanly() {
        ProcessTaskClaimDTO claim = new ProcessTaskClaimDTO();
        ProcessTaskPassDTO pass = new ProcessTaskPassDTO();
        ProcessTaskRejectDTO reject = new ProcessTaskRejectDTO();
        ProcessTaskBackDTO back = new ProcessTaskBackDTO();
        ProcessTaskTransferDTO transfer = new ProcessTaskTransferDTO();
        ProcessTaskDelegateDTO delegate = new ProcessTaskDelegateDTO();
        ProcessTaskResolveDelegateDTO resolveDelegate = new ProcessTaskResolveDelegateDTO();
        ProcessTaskCopyDTO copy = new ProcessTaskCopyDTO();
        ProcessTaskAddSignDTO addSign = new ProcessTaskAddSignDTO();

        service.claim(claim);
        service.pass(pass);
        service.reject(reject);
        service.back(back);
        service.transfer(transfer);
        service.delegate(delegate);
        service.resolveDelegate(resolveDelegate);
        service.copy(copy);
        service.addSign(addSign);

        verify(actionDispatcher).dispatch(claim, "10");
        verify(actionDispatcher).dispatch(pass, "10");
        verify(actionDispatcher).dispatch(reject, "10");
        verify(actionDispatcher).dispatch(back, "10");
        verify(actionDispatcher).dispatch(transfer, "10");
        verify(actionDispatcher).dispatch(delegate, "10");
        verify(actionDispatcher).dispatch(resolveDelegate, "10");
        verify(actionDispatcher).dispatch(copy, "10");
        verify(actionDispatcher).dispatch(addSign, "10");

        Task task = mock(Task.class);
        ApprovalContext approvalCtx = mock(ApprovalContext.class);
        when(guard.resolveAssigneeTaskContext("t-1", "10"))
                .thenReturn(new TaskExecutionContext(new ProcessInstanceDO().setId(1), task, 1));
        when(flowableFacade.getApprovalContext(task)).thenReturn(approvalCtx);
        when(scopeResolver.listActionCandidates(task, approvalCtx, "transfer", "10"))
                .thenReturn(List.of(new UserSelectorVO().setId(15).setNickname("王五")));
        assertEquals(1, service.getActionCandidates("t-1", "transfer").size());

        when(backEngine.buildBackConfig("t-1")).thenReturn(new BackConfigVO().setAllowBack(true));
        when(backEngine.getAvailableBackTargets("t-1")).thenReturn(List.of(new BackTargetNodeVO("u1", "初审")));
        assertTrue(service.getBackConfig("t-1").isAllowBack());
        assertEquals(1, service.getAvailableBackTargets("t-1").size());
    }

}
