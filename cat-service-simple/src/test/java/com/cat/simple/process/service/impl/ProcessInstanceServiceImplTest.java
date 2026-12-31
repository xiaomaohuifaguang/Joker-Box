package com.cat.simple.process.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.ProcessActionDispatcher;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.enums.ProcessStatusEnum;
import com.cat.simple.process.mapper.ProcessDefinitionMapper;
import com.cat.simple.process.mapper.ProcessHandleInfoMapper;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.mapper.ProcessTaskMapper;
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
import com.cat.simple.process.model.vo.NextUserTaskInfoVO;
import com.cat.simple.process.model.vo.PendingDirectReturnVO;
import com.cat.simple.process.model.vo.ProcessInstanceDetailVO;
import com.cat.simple.process.model.vo.ProcessInstanceVO;
import com.cat.simple.process.model.vo.ProcessTrackVO;
import com.cat.simple.process.service.ProcessFormService;
import com.cat.simple.system.service.PermissionService;
import org.flowable.engine.TaskService;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProcessInstanceServiceImpl 单元测试")
class ProcessInstanceServiceImplTest {

    @Mock private ProcessActionDispatcher actionDispatcher;
    @Mock private ProcessGuard guard;
    @Mock private ProcessInstanceMapper processInstanceMapper;
    @Mock private ProcessTaskMapper processTaskMapper;
    @Mock private ProcessDefinitionMapper processDefinitionMapper;
    @Mock private ProcessHandleInfoMapper processHandleInfoMapper;
    @Mock private FlowableFacade flowableFacade;
    @Mock private BackEngine backEngine;
    @Mock private ProcessFormService processFormService;
    @Mock private ProcessUserNameHelper userNameHelper;
    @Mock private PermissionService permissionService;
    @Mock private ObjectProvider<TaskService> taskServiceProvider;

    private ProcessInstanceServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProcessInstanceServiceImpl(
                actionDispatcher, guard, processInstanceMapper, processTaskMapper, processDefinitionMapper,
                processHandleInfoMapper, flowableFacade, backEngine, processFormService,
                userNameHelper, permissionService, taskServiceProvider);
        loginAs(10, false);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("start：校验申请中心分类权限码后同步发起流程，返回带申请人昵称与分类信息的实例视图")
    void startReturnsInstanceSynchronously() {
        ProcessStartDTO dto = new ProcessStartDTO();
        dto.setProcessDefinitionId(1);
        dto.setTitle("请假单");
        when(guard.assertDefinitionPublished(1, null)).thenReturn(new ProcessDefinitionDO()
                .setId(1).setProcessName("请假流程").setProcessCategory("oa"));
        when(permissionService.hasCode("process:application:oa")).thenReturn(true);
        when(actionDispatcher.dispatch(dto, "10")).thenReturn(new ProcessInstanceDO()
                .setId(88).setTitle("请假单").setCode("JB-20261214-0001")
                .setProcessStatus(ProcessStatusEnum.ACTIVE.getStatus()).setCreateBy("10"));
        when(userNameHelper.resolveUserNames(List.of("10"))).thenReturn(Map.of("10", "张三"));

        ProcessInstanceVO vo = service.start(dto);
        assertEquals(88, vo.getId());
        assertEquals("JB-20261214-0001", vo.getCode());
        assertEquals("张三", vo.getCreateByName());
        assertEquals("oa", vo.getProcessCategory());
        assertEquals("OA", vo.getProcessCategoryName());
    }

    @Test
    @DisplayName("saveDraft / start：无目标流程分类申请权限码时返回 403 且不执行落库/发起")
    void saveDraftAndStartDenyUnauthorizedCategory() {
        when(guard.assertDefinitionPublished(2, null)).thenReturn(new ProcessDefinitionDO()
                .setId(2).setVersion("1").setProcessName("OA报销").setProcessCategory("oa"));
        when(permissionService.hasCode("process:application:oa")).thenReturn(false);

        ProcessDraftSaveDTO draftDto = new ProcessDraftSaveDTO().setProcessDefinitionId(2).setTitle("报销");
        BaseBusinessException draftEx = assertThrows(BaseBusinessException.class, () -> service.saveDraft(draftDto));
        assertEquals(403, draftEx.getCode());

        ProcessStartDTO startDto = new ProcessStartDTO();
        startDto.setProcessDefinitionId(2);
        startDto.setTitle("报销");
        BaseBusinessException startEx = assertThrows(BaseBusinessException.class, () -> service.start(startDto));
        assertEquals(403, startEx.getCode());
        verifyNoInteractions(actionDispatcher);
    }

    @Test
    @DisplayName("queryApplicationPage / queryApprovalDonePage / getApplicationCounts：按视角锁定状态、校验分类权限并汇总角标")
    void applicationAndDoneQueriesEnforceCategoryAndReturnCounts() {
        when(permissionService.hasCode("process:application:oa")).thenReturn(true);
        Page<ProcessInstanceRow> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(new ProcessInstanceRow()
                .setId(101).setProcessCategory("oa").setCreateBy("10").setTitle("差旅报销")));
        when(processInstanceMapper.selectMyStartedPage(any(), any(), eq("1"), eq("10"))).thenReturn(page);
        when(userNameHelper.resolveUserNames(List.of("10"))).thenReturn(Map.of("10", "张三"));

        ApplicationInstanceQueryDTO appQuery = new ApplicationInstanceQueryDTO().setTab("running");
        appQuery.setProcessCategory("oa");
        PageResult<ProcessInstanceVO> appResult = service.queryApplicationPage(appQuery);
        assertEquals(1, appResult.getRecords().size());
        assertEquals("OA", appResult.getRecords().get(0).getProcessCategoryName());
        assertEquals("张三", appResult.getRecords().get(0).getCreateByName());

        // 非法 tab 报错
        ApplicationInstanceQueryDTO badTab = new ApplicationInstanceQueryDTO().setTab("unknown");
        badTab.setProcessCategory("oa");
        assertThrows(BaseBusinessException.class, () -> service.queryApplicationPage(badTab));

        // 申请中心角标合并计数
        ProcessStatusCountRow draftRow = new ProcessStatusCountRow();
        draftRow.setProcessStatus("0");
        draftRow.setCount(2);
        ProcessStatusCountRow runRow = new ProcessStatusCountRow();
        runRow.setProcessStatus("1");
        runRow.setCount(5);
        when(processInstanceMapper.countMyStartedByStatus("oa", "10")).thenReturn(List.of(draftRow, runRow));
        when(processTaskMapper.countApplyPendingTasks("oa", "10")).thenReturn(1L);
        ApplicationCountsVO counts = service.getApplicationCounts("oa");
        assertEquals(1L, counts.getPendingResubmit());
        assertEquals(2L, counts.getDraft());
        assertEquals(5L, counts.getRunning());

        // 审批中心我已办无审批分类权返回 403
        when(permissionService.hasCode("process:approval:oa")).thenReturn(false);
        ProcessQueryBaseDTO doneQuery = new ProcessQueryBaseDTO().setProcessCategory("oa");
        BaseBusinessException doneEx = assertThrows(BaseBusinessException.class,
                () -> service.queryApprovalDonePage(doneQuery));
        assertEquals(403, doneEx.getCode());
    }

    @Test
    @DisplayName("info：无关普通用户查看他人流程返回 403 越权拦截")
    void infoDeniesUnrelatedUser() {
        ProcessInstanceRow row = new ProcessInstanceRow()
                .setId(50)
                .setProcessDefinitionId(1)
                .setProcessDefinitionVersion("1")
                .setProcessInstanceId("fi-50")
                .setProcessStatus(ProcessStatusEnum.ACTIVE.getStatus())
                .setCreateBy("20");
        when(processInstanceMapper.selectInstanceById(50)).thenReturn(row);

        TaskService taskService = mock(TaskService.class);
        TaskQuery taskQuery = mock(TaskQuery.class);
        when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);
        when(taskService.createTaskQuery()).thenReturn(taskQuery);
        when(taskQuery.processInstanceId("fi-50")).thenReturn(taskQuery);
        when(taskQuery.taskCandidateOrAssigned("10")).thenReturn(taskQuery);
        when(taskQuery.count()).thenReturn(0L);
        when(processHandleInfoMapper.selectCount(any())).thenReturn(0L);

        BaseBusinessException ex = assertThrows(BaseBusinessException.class, () -> service.info(50, null));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("info：发起人可正常查看实例与轨迹，批量回填处理人昵称")
    void infoAllowsOwnerAndPopulatesTrackNames() {
        ProcessInstanceRow row = new ProcessInstanceRow()
                .setId(51)
                .setProcessDefinitionId(1)
                .setProcessDefinitionVersion("1")
                .setProcessInstanceId("fi-51")
                .setProcessStatus(ProcessStatusEnum.COMPLETED.getStatus())
                .setCreateBy("10");
        when(processInstanceMapper.selectInstanceById(51)).thenReturn(row);
        when(flowableFacade.getProcessTrack("fi-51")).thenReturn(new ProcessTrackVO());
        when(processHandleInfoMapper.selectByProcessInstanceId(51)).thenReturn(List.of(
                new ProcessHandleInfoDO().setId(1).setProcessInstanceId(51)
                        .setTaskDefinitionKey("start1").setHandleUser("10").setHandleType("apply").setRound(1)
        ));
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "张三"));

        ProcessInstanceDetailVO vo = service.info(51, null);
        assertEquals("张三", vo.getCreateByName());
        assertNotNull(vo.getProcessTrack());
        assertEquals("张三", vo.getProcessTrack().getProcessHandleInfoList().get(0).getHandleUserName());
    }

    @Test
    @DisplayName("info：传 taskId 时组装流程轨迹、审批记录并设置 currentNodeId")
    void infoWithTaskIdPopulatesProcessTrackAndCurrentNodeId() {
        ProcessInstanceRow row = new ProcessInstanceRow()
                .setId(52)
                .setProcessDefinitionId(1)
                .setProcessDefinitionVersion("1")
                .setProcessInstanceId("fi-52")
                .setProcessStatus(ProcessStatusEnum.ACTIVE.getStatus())
                .setCreateBy("10");
        when(processInstanceMapper.selectInstanceById(52)).thenReturn(row);

        Task task = mock(Task.class);
        when(task.getId()).thenReturn("task-52");
        when(task.getName()).thenReturn("部门审批");
        when(task.getProcessInstanceId()).thenReturn("fi-52");
        when(task.getTaskDefinitionKey()).thenReturn("deptApprove");
        when(task.getAssignee()).thenReturn("10");

        TaskService taskService = mock(TaskService.class);
        TaskQuery queryById = mock(TaskQuery.class);
        TaskQuery queryCandidate = mock(TaskQuery.class);
        TaskQuery queryActiveList = mock(TaskQuery.class);
        when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);
        when(taskService.createTaskQuery()).thenReturn(queryById, queryCandidate, queryActiveList);
        when(queryById.taskId("task-52")).thenReturn(queryById);
        when(queryById.singleResult()).thenReturn(task);
        when(queryCandidate.taskId("task-52")).thenReturn(queryCandidate);
        when(queryCandidate.taskCandidateUser("10")).thenReturn(queryCandidate);
        when(queryCandidate.singleResult()).thenReturn(null);
        when(queryActiveList.processInstanceId("fi-52")).thenReturn(queryActiveList);
        when(queryActiveList.list()).thenReturn(List.of(task));

        when(guard.resolveTaskRound(task)).thenReturn(1);
        when(flowableFacade.getProcessTrack("fi-52")).thenReturn(new ProcessTrackVO());
        when(processHandleInfoMapper.selectByProcessInstanceId(52)).thenReturn(List.of(
                new ProcessHandleInfoDO().setId(1).setProcessInstanceId(52)
                        .setTaskDefinitionKey("start1").setHandleUser("10").setHandleType("apply").setRound(1)
        ));
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "张三"));

        ProcessInstanceDetailVO vo = service.info(52, "task-52");
        assertNotNull(vo.getProcessTrack());
        assertEquals("deptApprove", vo.getProcessTrack().getCurrentNodeId());
        assertEquals(2, vo.getProcessTrack().getProcessHandleInfoList().size());
        assertEquals("to_do", vo.getProcessTrack().getProcessHandleInfoList().get(1).getHandleType());
    }

    @Test
    @DisplayName("info：命中直返栈且关闭网关防绕过时隐藏 nextUserTaskInfos；开启网关防绕过时照常透出")
    void infoHandlesPendingDirectReturnAndNextUserTaskInfos() {
        ProcessInstanceRow row = new ProcessInstanceRow()
                .setId(53)
                .setProcessDefinitionId(1)
                .setProcessDefinitionVersion("1")
                .setProcessInstanceId("fi-53")
                .setProcessStatus(ProcessStatusEnum.ACTIVE.getStatus())
                .setCreateBy("10");
        when(processInstanceMapper.selectInstanceById(53)).thenReturn(row);
        when(processDefinitionMapper.selectById(1))
                .thenReturn(new ProcessDefinitionDO().setId(1).setProcessKey("proc_1"));

        Task task = mock(Task.class);
        when(task.getId()).thenReturn("task-53");
        when(task.getName()).thenReturn("申请人修改");
        when(task.getProcessInstanceId()).thenReturn("fi-53");
        when(task.getTaskDefinitionKey()).thenReturn("applyNode");
        when(task.getAssignee()).thenReturn("10");

        TaskService taskService = mock(TaskService.class);
        TaskQuery queryById = mock(TaskQuery.class);
        TaskQuery queryCandidate = mock(TaskQuery.class);
        TaskQuery queryActiveList = mock(TaskQuery.class);
        when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);
        when(taskService.createTaskQuery()).thenReturn(queryById, queryCandidate, queryActiveList,
                queryById, queryCandidate, queryActiveList);
        when(queryById.taskId("task-53")).thenReturn(queryById);
        when(queryById.singleResult()).thenReturn(task);
        when(queryCandidate.taskId("task-53")).thenReturn(queryCandidate);
        when(queryCandidate.taskCandidateUser("10")).thenReturn(queryCandidate);
        when(queryCandidate.singleResult()).thenReturn(null);
        when(queryActiveList.processInstanceId("fi-53")).thenReturn(queryActiveList);
        when(queryActiveList.list()).thenReturn(List.of(task));
        when(guard.resolveTaskRound(task)).thenReturn(2);
        when(flowableFacade.getProcessTrack("fi-53")).thenReturn(new ProcessTrackVO());
        when(processHandleInfoMapper.selectByProcessInstanceId(53)).thenReturn(List.of());
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "张三"));

        // 1. gatewayGuardEnabled = false → 隐藏 nextUserTaskInfos
        when(backEngine.getPendingDirectReturn(task))
                .thenReturn(new PendingDirectReturnVO("cfo", "CFO终审", false));
        ProcessInstanceDetailVO noGuardVo = service.info(53, "task-53");
        assertNotNull(noGuardVo.getPendingDirectReturn());
        assertEquals("cfo", noGuardVo.getPendingDirectReturn().getReturnToNodeId());
        assertTrue(noGuardVo.getNextUserTaskInfos().isEmpty());

        // 2. gatewayGuardEnabled = true → 照常透出 nextUserTaskInfos
        when(backEngine.getPendingDirectReturn(task))
                .thenReturn(new PendingDirectReturnVO("cfo", "CFO终审", true));
        when(flowableFacade.findNextUserTaskInfos("proc_1", "1", "applyNode"))
                .thenReturn(List.of(new NextUserTaskInfoVO()
                        .setAssigneeStrategy("prev_choose")
                        .setApprovalMode("single")
                        .setChooseRequired(true)
                        .setChooseMultiple(false)
                        .setNodeId("mgr")
                        .setNodeName("经理审批")));
        ProcessInstanceDetailVO guardVo = service.info(53, "task-53");
        assertEquals(1, guardVo.getNextUserTaskInfos().size());
        NextUserTaskInfoVO nextInfo = guardVo.getNextUserTaskInfos().get(0);
        assertEquals("mgr", nextInfo.getNodeId());
        assertEquals("prev_choose", nextInfo.getAssigneeStrategy());
        assertEquals("single", nextInfo.getApprovalMode());
        assertTrue(nextInfo.isChooseRequired());
        assertFalse(nextInfo.isChooseMultiple());
    }

    private void loginAs(int userId, boolean admin) {
        LoginUser user = new LoginUser().setUserId(userId).setUsername("u" + userId).setAdmin(admin);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

}
