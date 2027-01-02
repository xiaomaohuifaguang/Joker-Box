package com.cat.simple.process.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.ProcessActionDispatcher;
import com.cat.simple.process.engine.approval.AddSignState;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidatePoolRule;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.enums.ApprovalModeEnum;
import com.cat.simple.process.enums.AssigneeStrategyEnum;
import com.cat.simple.process.enums.ProcessStatusEnum;
import com.cat.simple.process.mapper.ProcessCcMapper;
import com.cat.simple.process.mapper.ProcessDefinitionMapper;
import com.cat.simple.process.mapper.ProcessHandleInfoMapper;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.mapper.ProcessTaskMapper;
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
import com.cat.simple.process.model.vo.NextUserTaskInfoVO;
import com.cat.simple.process.model.vo.PendingDirectReturnVO;
import com.cat.simple.process.model.vo.ProcessCcVO;
import com.cat.simple.process.model.vo.ProcessInstanceDetailVO;
import com.cat.simple.process.model.vo.ProcessInstanceVO;
import com.cat.simple.process.model.vo.ProcessTrackVO;
import com.cat.simple.process.service.ProcessFormService;
import com.cat.simple.system.service.PermissionService;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.task.api.DelegationState;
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

import java.math.BigDecimal;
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
    @Mock private ProcessCcMapper processCcMapper;
    @Mock private FlowableFacade flowableFacade;
    @Mock private CandidateResolver candidateResolver;
    @Mock private BackEngine backEngine;
    @Mock private ProcessFormService processFormService;
    @Mock private ProcessUserNameHelper userNameHelper;
    @Mock private PermissionService permissionService;
    @Mock private ObjectProvider<TaskService> taskServiceProvider;
    @Mock private ObjectProvider<RuntimeService> runtimeServiceProvider;

    private ProcessInstanceServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProcessInstanceServiceImpl(
                actionDispatcher, guard, processInstanceMapper, processTaskMapper, processDefinitionMapper,
                processHandleInfoMapper, processCcMapper, flowableFacade, candidateResolver, backEngine,
                processFormService, userNameHelper, permissionService, taskServiceProvider, runtimeServiceProvider);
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

        Task otherTask = mock(Task.class);
        when(otherTask.getAssignee()).thenReturn("20");
        TaskService taskService = mock(TaskService.class);
        TaskQuery taskQuery = mock(TaskQuery.class);
        when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);
        when(taskService.createTaskQuery()).thenReturn(taskQuery);
        when(taskQuery.processInstanceId("fi-50")).thenReturn(taskQuery);
        when(taskQuery.list()).thenReturn(List.of(otherTask));
        when(processHandleInfoMapper.selectByProcessInstanceId(50)).thenReturn(List.of());

        BaseBusinessException ex = assertThrows(BaseBusinessException.class, () -> service.info(50, null));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("info：发起人可正常查看实例与轨迹，单次批量回填处理人昵称且已完结实例不查 ACT_RU_TASK")
    void infoAllowsOwnerAndPopulatesTrackNames() {
        ProcessInstanceRow row = new ProcessInstanceRow()
                .setId(51)
                .setProcessDefinitionId(1)
                .setProcessDefinitionVersion("1")
                .setProcessInstanceId("fi-51")
                .setProcessStatus(ProcessStatusEnum.COMPLETED.getStatus())
                .setCreateBy("10");
        when(processInstanceMapper.selectInstanceById(51)).thenReturn(row);
        when(flowableFacade.listHistoricActivities("fi-51")).thenReturn(List.of());
        when(flowableFacade.buildProcessTrack(List.of())).thenReturn(new ProcessTrackVO());
        when(processHandleInfoMapper.selectByProcessInstanceId(51)).thenReturn(List.of(
                new ProcessHandleInfoDO().setId(1).setProcessInstanceId(51)
                        .setTaskDefinitionKey("start1").setHandleUser("10").setHandleType("apply").setRound(1)
        ));
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "张三"));

        ProcessInstanceDetailVO vo = service.info(51, null);
        assertEquals("张三", vo.getCreateByName());
        assertNotNull(vo.getProcessTrack());
        assertEquals("张三", vo.getProcessTrack().getProcessHandleInfoList().get(0).getHandleUserName());
        verify(userNameHelper, times(1)).resolveUserNames(any());
        verifyNoInteractions(taskServiceProvider);
    }

    @Test
    @DisplayName("info：传 taskId 时单次拉取活跃任务与实例变量，消除 round N+1 并单次批量回填昵称")
    void infoWithTaskIdPopulatesProcessTrackAndCurrentNodeId() {
        ProcessInstanceRow row = new ProcessInstanceRow()
                .setId(52)
                .setProcessDefinitionId(1)
                .setProcessDefinitionVersion("1")
                .setProcessKey("proc_1")
                .setProcessInstanceId("fi-52")
                .setProcessStatus(ProcessStatusEnum.ACTIVE.getStatus())
                .setCreateBy("10");
        when(processInstanceMapper.selectInstanceById(52)).thenReturn(row);

        Task task = mock(Task.class);
        when(task.getId()).thenReturn("task-52");
        when(task.getName()).thenReturn("部门审批");
        when(task.getProcessInstanceId()).thenReturn("fi-52");
        when(task.getProcessDefinitionId()).thenReturn("proc_1:1:def-52");
        when(task.getTaskDefinitionKey()).thenReturn("deptApprove");
        when(task.getAssignee()).thenReturn("10");

        TaskService taskService = mock(TaskService.class);
        TaskQuery queryActiveList = mock(TaskQuery.class);
        when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);
        when(taskService.createTaskQuery()).thenReturn(queryActiveList);
        when(queryActiveList.processInstanceId("fi-52")).thenReturn(queryActiveList);
        when(queryActiveList.list()).thenReturn(List.of(task));

        RuntimeService runtimeService = mock(RuntimeService.class);
        Map<String, Object> processVars = Map.of("nodeRound_deptApprove", 2);
        when(runtimeServiceProvider.getIfAvailable()).thenReturn(runtimeService);
        when(runtimeService.getVariables("fi-52")).thenReturn(processVars);

        when(guard.resolveTaskRound(task, processVars)).thenReturn(2);
        when(flowableFacade.listHistoricActivities("fi-52")).thenReturn(List.of());
        when(flowableFacade.buildProcessTrack(List.of())).thenReturn(new ProcessTrackVO());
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
        assertEquals(2, vo.getProcessTrack().getProcessHandleInfoList().get(1).getRound());
        // 仅 1 次 ACT_RU_TASK 查询、1 次批量昵称解析、不查 cat_process_definition
        verify(taskService, times(1)).createTaskQuery();
        verify(userNameHelper, times(1)).resolveUserNames(any());
        verify(flowableFacade).findTaskNextUserTaskInfos(eq("proc_1:1:def-52"), isNull(), eq("1"), eq("deptApprove"), anyBoolean(), any());
        verifyNoInteractions(processDefinitionMapper);
    }

    @Test
    @DisplayName("info：命中直返栈且关闭网关防绕过时隐藏 nextUserTaskInfos；开启网关防绕过时照常透出")
    void infoHandlesPendingDirectReturnAndNextUserTaskInfos() {
        ProcessInstanceRow row = new ProcessInstanceRow()
                .setId(53)
                .setProcessDefinitionId(1)
                .setProcessDefinitionVersion("1")
                .setProcessKey("proc_1")
                .setProcessInstanceId("fi-53")
                .setProcessStatus(ProcessStatusEnum.ACTIVE.getStatus())
                .setCreateBy("10");
        when(processInstanceMapper.selectInstanceById(53)).thenReturn(row);

        Task task = mock(Task.class);
        when(task.getId()).thenReturn("task-53");
        when(task.getName()).thenReturn("申请人修改");
        when(task.getProcessInstanceId()).thenReturn("fi-53");
        when(task.getProcessDefinitionId()).thenReturn("proc_1:1:def-53");
        when(task.getTaskDefinitionKey()).thenReturn("applyNode");
        when(task.getAssignee()).thenReturn("10");

        TaskService taskService = mock(TaskService.class);
        TaskQuery queryActiveList = mock(TaskQuery.class);
        when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);
        when(taskService.createTaskQuery()).thenReturn(queryActiveList);
        when(queryActiveList.processInstanceId("fi-53")).thenReturn(queryActiveList);
        when(queryActiveList.list()).thenReturn(List.of(task));

        when(guard.resolveTaskRound(task)).thenReturn(2);
        when(flowableFacade.listHistoricActivities("fi-53")).thenReturn(List.of());
        when(flowableFacade.buildProcessTrack(List.of())).thenReturn(new ProcessTrackVO());
        when(processHandleInfoMapper.selectByProcessInstanceId(53)).thenReturn(List.of());
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "张三"));

        // 1. gatewayGuardEnabled = false → 隐藏 nextUserTaskInfos
        when(backEngine.getPendingDirectReturn(eq(task), any()))
                .thenReturn(new PendingDirectReturnVO("cfo", "CFO终审", false));
        ProcessInstanceDetailVO noGuardVo = service.info(53, "task-53");
        assertNotNull(noGuardVo.getPendingDirectReturn());
        assertEquals("cfo", noGuardVo.getPendingDirectReturn().getReturnToNodeId());
        assertTrue(noGuardVo.getNextUserTaskInfos().isEmpty());

        // 2. gatewayGuardEnabled = true → 照常透出 nextUserTaskInfos（直接按 procDefId 走内存 BpmnModel 缓存）
        when(backEngine.getPendingDirectReturn(eq(task), any()))
                .thenReturn(new PendingDirectReturnVO("cfo", "CFO终审", true));
        when(candidateResolver.willLeaveNodeOnThisPass(eq(task), any(), any())).thenReturn(true);
        when(flowableFacade.findTaskNextUserTaskInfos(eq("proc_1:1:def-53"), isNull(), eq("1"), eq("applyNode"), eq(true), any()))
                .thenReturn(List.of(new NextUserTaskInfoVO()
                        .setAssigneeStrategy("prev_choose")
                        .setApprovalMode("single")
                        .setChooseSelectable(true)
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

    @Test
    @DisplayName("info：PENDING 委派态对受托人收口按钮为 resolve_delegate 并隐藏下一跳选人；对原委派人只读透出受托人信息")
    void infoHandlesPendingDelegationForDelegateeAndOwner() {
        ProcessInstanceRow row = new ProcessInstanceRow()
                .setId(54)
                .setProcessDefinitionId(1)
                .setProcessDefinitionVersion("1")
                .setProcessKey("proc_1")
                .setProcessInstanceId("fi-54")
                .setProcessStatus(ProcessStatusEnum.ACTIVE.getStatus())
                .setCreateBy("10");
        when(processInstanceMapper.selectInstanceById(54)).thenReturn(row);

        Task task = mock(Task.class);
        when(task.getId()).thenReturn("task-54");
        when(task.getName()).thenReturn("经理审批");
        when(task.getProcessInstanceId()).thenReturn("fi-54");
        when(task.getTaskDefinitionKey()).thenReturn("mgr");
        when(task.getDelegationState()).thenReturn(DelegationState.PENDING);
        when(task.getOwner()).thenReturn("10");
        when(task.getAssignee()).thenReturn("15");

        TaskService taskService = mock(TaskService.class);
        TaskQuery queryActiveList = mock(TaskQuery.class);
        TaskQuery queryCandidate = mock(TaskQuery.class);
        when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);
        when(taskService.createTaskQuery()).thenReturn(queryActiveList, queryCandidate);
        when(queryActiveList.processInstanceId("fi-54")).thenReturn(queryActiveList);
        when(queryActiveList.list()).thenReturn(List.of(task));
        when(queryCandidate.taskId("task-54")).thenReturn(queryCandidate);
        when(queryCandidate.taskCandidateUser("10")).thenReturn(queryCandidate);
        when(queryCandidate.singleResult()).thenReturn(null);

        when(guard.resolveTaskRound(task)).thenReturn(1);
        when(flowableFacade.listHistoricActivities("fi-54")).thenReturn(List.of());
        when(flowableFacade.buildProcessTrack(List.of())).thenReturn(new ProcessTrackVO());
        when(processHandleInfoMapper.selectByProcessInstanceId(54)).thenReturn(List.of());
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "张三", "15", "王五"));

        // 1. 原委派人(10)点入只读详情：无按钮，但透出 delegationState=PENDING、ownerName、assigneeName
        ProcessInstanceDetailVO ownerView = service.info(54, "task-54");
        assertEquals("PENDING", ownerView.getDelegationState());
        assertEquals("张三", ownerView.getOwnerName());
        assertEquals("王五", ownerView.getAssigneeName());
        assertNull(ownerView.getButtonActions());
        assertTrue(ownerView.getNextUserTaskInfos().isEmpty());

        // 2. 受托人(15)点入办理页：直接从 activeTasks 命中权限且跳过 candidate 查询，buttonActions 收口为 ["resolve_delegate"]
        loginAs(15, false);
        when(taskService.createTaskQuery()).thenReturn(queryActiveList);
        ProcessInstanceDetailVO delegateeView = service.info(54, "task-54");
        assertEquals("PENDING", delegateeView.getDelegationState());
        assertEquals(List.of("resolve_delegate"), delegateeView.getButtonActions());
        assertTrue(delegateeView.getNextUserTaskInfos().isEmpty());
        assertNull(delegateeView.getBackConfig());
    }

    @Test
    @DisplayName("info：纯被抄送人凭 cat_process_cc 放行只读查看且绝不触发写库更新已读")
    void infoAllowsCcRecipientPureReadOnly() {
        ProcessInstanceRow row = new ProcessInstanceRow()
                .setId(58)
                .setProcessDefinitionId(1)
                .setProcessDefinitionVersion("1")
                .setProcessInstanceId("fi-58")
                .setProcessStatus(ProcessStatusEnum.COMPLETED.getStatus())
                .setCreateBy("20");
        when(processInstanceMapper.selectInstanceById(58)).thenReturn(row);
        when(processHandleInfoMapper.selectByProcessInstanceId(58)).thenReturn(List.of());
        when(processCcMapper.existsByInstanceAndUser(58, "10")).thenReturn(true);
        when(flowableFacade.listHistoricActivities("fi-58")).thenReturn(List.of());
        when(flowableFacade.buildProcessTrack(List.of())).thenReturn(new ProcessTrackVO());
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("20", "李四"));

        ProcessInstanceDetailVO vo = service.info(58, null);
        assertEquals("李四", vo.getCreateByName());
        verify(processCcMapper, never()).markRead(any(), any(), any());

        // 草稿态 info 透出 startEvent 发起抄送配置（allowCopy + copyScope）
        ProcessInstanceRow draftRow = new ProcessInstanceRow()
                .setId(59).setProcessDefinitionId(1).setProcessDefinitionVersion("1")
                .setProcessKey("proc_draft").setProcessStatus(ProcessStatusEnum.DRAFT.getStatus()).setCreateBy("10");
        StartEvent draftStart = new StartEvent();
        draftStart.setId("start1");
        ExtensionElement allowEl = new ExtensionElement();
        allowEl.setName("allowCopy");
        allowEl.setElementText("true");
        ExtensionElement scopeEl = new ExtensionElement();
        scopeEl.setName("copyScope");
        scopeEl.setElementText("same_org");
        draftStart.addExtensionElement(allowEl);
        draftStart.addExtensionElement(scopeEl);
        when(processInstanceMapper.selectInstanceById(59)).thenReturn(draftRow);
        when(flowableFacade.getStartEvent("proc_draft", "1")).thenReturn(draftStart);
        when(flowableFacade.findStartNextUserTaskInfos("proc_draft", "1")).thenReturn(List.of());
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "张三"));

        ProcessInstanceDetailVO draftVo = service.info(59, null);
        assertEquals(Boolean.TRUE, draftVo.getAllowCopy());
        assertEquals("same_org", draftVo.getCopyScope());
    }

    @Test
    @DisplayName("抄送收件箱分页、单条已读与按分类全部已读：校验分类权限、过滤 readStatus 并单次批量回填姓名")
    void ccPageAndReadOperationsWorkCleanly() {
        when(permissionService.hasCode("process:approval:oa")).thenReturn(true);
        Page<ProcessCcRow> ccPage = new Page<>(1, 10, 1);
        ccPage.setRecords(List.of(new ProcessCcRow()
                .setCcId(101).setInstanceId(58).setProcessCategory("oa")
                .setTitle("报销单").setCreateBy("20").setLastFromUserId("30")
                .setLastSourceType("MANUAL").setCcCount(2).setReadStatus("0")));
        when(processCcMapper.selectCcPage(any(), any(), eq("10"))).thenReturn(ccPage);
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("20", "李四", "30", "王五"));

        ProcessCcQueryDTO query = new ProcessCcQueryDTO().setReadStatus("0");
        query.setProcessCategory("oa");
        PageResult<ProcessCcVO> result = service.queryApprovalCcPage(query);
        assertEquals(1, result.getRecords().size());
        ProcessCcVO vo = result.getRecords().get(0);
        assertEquals("OA", vo.getProcessCategoryName());
        assertEquals("李四", vo.getCreateByName());
        assertEquals("王五", vo.getLastFromUserName());
        assertEquals(2, vo.getCcCount());

        ProcessCcQueryDTO badStatus = new ProcessCcQueryDTO().setReadStatus("9");
        badStatus.setProcessCategory("oa");
        assertThrows(BaseBusinessException.class, () -> service.queryApprovalCcPage(badStatus));

        service.markCcRead(new ProcessCcReadDTO().setInstanceId(58));
        verify(processCcMapper).markRead(eq(58), eq("10"), any());

        service.markAllCcRead(new ProcessCcReadAllDTO().setProcessCategory("oa"));
        verify(processCcMapper).markAllRead(eq("oa"), eq("10"), any());

        when(permissionService.hasCode("process:approval:default")).thenReturn(false);
        BaseBusinessException ex = assertThrows(BaseBusinessException.class,
                () -> service.markAllCcRead(new ProcessCcReadAllDTO().setProcessCategory("default")));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("info：临时加签态按节点交集收口按钮、透出加签发起人昵称并隐藏前加签下一跳选人")
    void infoHandlesAddSignStateAndNormalAddSignConfig() {
        ProcessInstanceRow row = new ProcessInstanceRow()
                .setId(60).setProcessDefinitionId(1).setProcessDefinitionVersion("1")
                .setProcessKey("proc_as").setProcessInstanceId("fi-60")
                .setProcessStatus(ProcessStatusEnum.ACTIVE.getStatus()).setCreateBy("8");
        when(processInstanceMapper.selectInstanceById(60)).thenReturn(row);

        Task task = mock(Task.class);
        when(task.getId()).thenReturn("task-60");
        when(task.getName()).thenReturn("经理审批");
        when(task.getProcessInstanceId()).thenReturn("fi-60");
        when(task.getProcessDefinitionId()).thenReturn("proc_as:1:def-60");
        when(task.getTaskDefinitionKey()).thenReturn("mgr");
        when(task.getAssignee()).thenReturn("10");

        TaskService taskService = mock(TaskService.class);
        TaskQuery queryActiveList = mock(TaskQuery.class);
        when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);
        when(taskService.createTaskQuery()).thenReturn(queryActiveList);
        when(queryActiveList.processInstanceId("fi-60")).thenReturn(queryActiveList);
        when(queryActiveList.list()).thenReturn(List.of(task));
        when(flowableFacade.listHistoricActivities("fi-60")).thenReturn(List.of());
        when(flowableFacade.buildProcessTrack(List.of())).thenReturn(new ProcessTrackVO());
        when(processHandleInfoMapper.selectByProcessInstanceId(60)).thenReturn(List.of());
        when(guard.resolveTaskRound(task)).thenReturn(1);

        // 节点仅开启 pass/copy/add_sign（未开启 reject）
        ApprovalContext nodeCtx = new ApprovalContext(
                AssigneeStrategyEnum.SPECIFIED, ApprovalModeEnum.COUNTERSIGN, null,
                CandidatePoolRule.ofUsers(10, 20),
                BigDecimal.ONE, BigDecimal.ONE, List.of("pass", "copy", "add_sign"), null, null, null);
        when(flowableFacade.getApprovalContext(task)).thenReturn(nodeCtx);
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("8", "发起人", "10", "张三", "20", "李四"));

        // 1. 前加签态（由 20 发起，剩余 1 人）：按钮取交集为 [pass, copy]（不含 reject），隐藏 nextUserTaskInfos
        when(guard.getTaskAddSignState("task-60")).thenReturn(new AddSignState("before", "20", List.of("30")));
        ProcessInstanceDetailVO beforeVo = service.info(60, "task-60");
        assertEquals("before", beforeVo.getAddSignType());
        assertEquals("20", beforeVo.getAddSignFromUserId());
        assertEquals("李四", beforeVo.getAddSignFromUserName());
        assertEquals(1, beforeVo.getAddSignPendingCount());
        assertEquals(List.of("pass", "copy"), beforeVo.getButtonActions());
        assertTrue(beforeVo.getNextUserTaskInfos().isEmpty());
        assertNull(beforeVo.getAddSignScope());

        // 2. 正常开启 add_sign 态：透出 addSignScope 与 allowedAddSignTypes=[before, after, parallel]
        when(guard.getTaskAddSignState("task-60")).thenReturn(null);
        when(candidateResolver.willLeaveNodeOnThisPass(eq(task), eq(nodeCtx), any())).thenReturn(false);
        when(flowableFacade.findTaskNextUserTaskInfos(eq("proc_as:1:def-60"), isNull(), eq("1"), eq("mgr"), eq(false), any()))
                .thenReturn(List.of());
        ProcessInstanceDetailVO normalVo = service.info(60, "task-60");
        assertEquals("all", normalVo.getAddSignScope());
        assertEquals(List.of("before", "after", "parallel"), normalVo.getAllowedAddSignTypes());
        assertNull(normalVo.getAddSignType());
    }

    private void loginAs(int userId, boolean admin) {
        LoginUser user = new LoginUser().setUserId(userId).setUsername("u" + userId).setAdmin(admin);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

}
