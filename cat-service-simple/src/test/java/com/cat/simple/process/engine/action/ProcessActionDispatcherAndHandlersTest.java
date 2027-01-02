package com.cat.simple.process.engine.action;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.ProcessCodeGenerator;
import com.cat.simple.process.engine.action.handler.AddSignTaskHandler;
import com.cat.simple.process.engine.action.handler.AutoPassTaskHandler;
import com.cat.simple.process.engine.action.handler.BackTaskHandler;
import com.cat.simple.process.engine.action.handler.ClaimTaskHandler;
import com.cat.simple.process.engine.action.handler.CopyTaskHandler;
import com.cat.simple.process.engine.action.handler.DelegateTaskHandler;
import com.cat.simple.process.engine.action.handler.PassTaskHandler;
import com.cat.simple.process.engine.action.handler.RejectTaskHandler;
import com.cat.simple.process.engine.action.handler.ResolveDelegateTaskHandler;
import com.cat.simple.process.engine.action.handler.StartProcessHandler;
import com.cat.simple.process.engine.action.handler.TransferTaskHandler;
import com.cat.simple.process.engine.approval.AddSignState;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.ApprovalUserTaskParseHandler;
import com.cat.simple.process.engine.approval.CandidatePoolRule;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.approval.TaskAssigneeScopeResolver;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.engine.back.BackResult;
import com.cat.simple.process.engine.bpmn.BpmnModelGetter;
import com.cat.simple.process.engine.delegate.ProcessCcDelegate;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.LoggingProcessLifecycleHook;
import com.cat.simple.process.engine.hook.ProcessHookContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.hook.ProcessLifecycleHook;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.engine.recorder.ProcessCcRecorder;
import com.cat.simple.process.enums.ApprovalModeEnum;
import com.cat.simple.process.enums.AssigneeStrategyEnum;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.enums.ProcessStatusEnum;
import com.cat.simple.process.mapper.ProcessCcMapper;
import com.cat.simple.process.mapper.ProcessHandleInfoMapper;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.dto.ProcessStartDTO;
import com.cat.simple.process.model.dto.ProcessTaskAddSignDTO;
import com.cat.simple.process.model.dto.ProcessTaskBackDTO;
import com.cat.simple.process.model.dto.ProcessTaskClaimDTO;
import com.cat.simple.process.model.dto.ProcessTaskCopyDTO;
import com.cat.simple.process.model.dto.ProcessTaskDelegateDTO;
import com.cat.simple.process.model.dto.ProcessTaskPassDTO;
import com.cat.simple.process.model.dto.ProcessTaskRejectDTO;
import com.cat.simple.process.model.dto.ProcessTaskResolveDelegateDTO;
import com.cat.simple.process.model.dto.ProcessTaskTransferDTO;
import com.cat.simple.process.model.entity.ProcessCcDO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.service.ProcessFormService;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.UserService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.ServiceTask;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.Execution;
import org.flowable.engine.runtime.ExecutionQuery;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.runtime.ProcessInstanceQuery;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProcessActionDispatcher、六大独立 Handler 与 Hook 分发器单元测试")
class ProcessActionDispatcherAndHandlersTest {

    @Mock private ObjectProvider<RuntimeService> runtimeServiceProvider;
    @Mock private ObjectProvider<TaskService> taskServiceProvider;
    @Mock private RuntimeService runtimeService;
    @Mock private TaskService taskService;
    @Mock private ProcessInstanceMapper processInstanceMapper;
    @Mock private ProcessGuard guard;
    @Mock private HandleInfoRecorder recorder;
    @Mock private ProcessCcRecorder ccRecorder;
    @Mock private ProcessHandleInfoMapper processHandleInfoMapper;
    @Mock private ProcessHookDispatcher hookDispatcher;
    @Mock private FlowableFacade flowableFacade;
    @Mock private BpmnModelGetter bpmnModelGetter;
    @Mock private CandidateResolver candidateResolver;
    @Mock private TaskAssigneeScopeResolver scopeResolver;
    @Mock private BackEngine backEngine;
    @Mock private ProcessCodeGenerator codeGenerator;
    @Mock private ProcessFormService processFormService;
    @Mock private UserService userService;

    private StartProcessHandler startHandler;
    private ClaimTaskHandler claimHandler;
    private PassTaskHandler passHandler;
    private RejectTaskHandler rejectHandler;
    private BackTaskHandler backHandler;
    private TransferTaskHandler transferHandler;
    private DelegateTaskHandler delegateHandler;
    private ResolveDelegateTaskHandler resolveDelegateHandler;
    private CopyTaskHandler copyHandler;
    private AddSignTaskHandler addSignHandler;
    private AutoPassTaskHandler autoPassHandler;
    private ProcessCcDelegate ccDelegate;
    private ProcessActionDispatcher dispatcher;

    @BeforeAll
    static void initMybatisLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ProcessInstanceDO.class);
    }

    @BeforeEach
    void setUp() {
        lenient().when(runtimeServiceProvider.getIfAvailable()).thenReturn(runtimeService);
        lenient().when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);

        startHandler = new StartProcessHandler(
                runtimeServiceProvider, taskServiceProvider, processInstanceMapper, guard,
                recorder, hookDispatcher, flowableFacade, bpmnModelGetter,
                candidateResolver, scopeResolver, ccRecorder, codeGenerator, processFormService);
        claimHandler = new ClaimTaskHandler(guard, recorder, hookDispatcher, taskServiceProvider);
        passHandler = new PassTaskHandler(
                guard, recorder, hookDispatcher, taskServiceProvider,
                processFormService, flowableFacade, candidateResolver);
        rejectHandler = new RejectTaskHandler(guard, recorder, hookDispatcher, runtimeServiceProvider, flowableFacade);
        backHandler = new BackTaskHandler(guard, recorder, hookDispatcher, backEngine);
        transferHandler = new TransferTaskHandler(
                guard, recorder, hookDispatcher, taskServiceProvider, flowableFacade, scopeResolver);
        delegateHandler = new DelegateTaskHandler(
                guard, recorder, hookDispatcher, taskServiceProvider, flowableFacade, scopeResolver);
        resolveDelegateHandler = new ResolveDelegateTaskHandler(
                guard, recorder, hookDispatcher, taskServiceProvider, processFormService, userService);
        copyHandler = new CopyTaskHandler(guard, recorder, hookDispatcher, flowableFacade, scopeResolver, ccRecorder);
        addSignHandler = new AddSignTaskHandler(
                guard, recorder, hookDispatcher, taskServiceProvider, runtimeServiceProvider,
                flowableFacade, scopeResolver, processFormService);
        autoPassHandler = new AutoPassTaskHandler(taskServiceProvider, guard, recorder, hookDispatcher);
        ccDelegate = new ProcessCcDelegate(candidateResolver, guard, processHandleInfoMapper, ccRecorder, recorder);

        dispatcher = new ProcessActionDispatcher(List.of(
                startHandler, claimHandler, passHandler, rejectHandler, backHandler,
                transferHandler, delegateHandler, resolveDelegateHandler, copyHandler, addSignHandler));
    }

    @Test
    @DisplayName("ProcessHookDispatcher：全局钩子拦截所有动作，专属钩子按 supports() 精准过滤")
    @SuppressWarnings("unchecked")
    void hookDispatcherFiltersBySupportsAndPreservesOrder() {
        List<String> calls = new ArrayList<>();
        ProcessLifecycleHook globalHook = new ProcessLifecycleHook() {
            @Override
            public void before(ProcessHookContext ctx) {
                calls.add("global:before:" + ctx.handleType());
            }

            @Override
            public void after(ProcessHookContext ctx) {
                calls.add("global:after:" + ctx.handleType());
            }
        };
        ProcessLifecycleHook passOnlyHook = new ProcessLifecycleHook() {
            @Override
            public Set<HandleTypeEnum> supports() {
                return Set.of(HandleTypeEnum.PASS);
            }

            @Override
            public void before(ProcessHookContext ctx) {
                calls.add("passOnly:before");
            }
        };
        LoggingProcessLifecycleHook demoHook = new LoggingProcessLifecycleHook();

        ObjectProvider<ProcessLifecycleHook> provider = mock(ObjectProvider.class);
        when(provider.orderedStream()).thenAnswer(inv -> Stream.of(globalHook, passOnlyHook, demoHook));
        ProcessHookDispatcher realHookDispatcher = new ProcessHookDispatcher(provider);

        realHookDispatcher.before(new ProcessHookContext(HandleTypeEnum.CLAIM, null, "t1", "10", null, null));
        realHookDispatcher.before(new ProcessHookContext(HandleTypeEnum.PASS, null, "t2", "10", null, null));
        realHookDispatcher.after(new ProcessHookContext(HandleTypeEnum.PASS, null, "t2", "10", null, null));

        assertEquals(List.of(
                "global:before:CLAIM",
                "global:before:PASS",
                "passOnly:before",
                "global:after:PASS"
        ), calls);
    }

    @Test
    @DisplayName("ProcessActionDispatcher：重复注册启动期报错，未注册 DTO 抛业务异常")
    void dispatcherGuardsRegistrationAndRouting() {
        assertThrows(IllegalStateException.class,
                () -> new ProcessActionDispatcher(List.of(claimHandler, claimHandler)));
        assertThrows(BaseBusinessException.class,
                () -> dispatcher.dispatch("unknown-dto", "10"));
    }

    @Test
    @DisplayName("StartProcessHandler：经由 Dispatcher 路由，草稿按原版本启动并自动通过 applyNode")
    void startFromDraftRoutesThroughDispatcher() {
        ProcessStartDTO dto = new ProcessStartDTO();
        dto.setId(7);
        dto.setTitle("采购申请");
        dto.setGlobalFormData(Map.of("amount", 100));
        dto.setCcUserIds(List.of(12, 15));
        dto.setCcRemark("请知悉");

        ProcessInstanceDO draft = new ProcessInstanceDO()
                .setId(7).setProcessDefinitionId(1).setProcessDefinitionVersion("2")
                .setProcessStatus(ProcessStatusEnum.DRAFT.getStatus()).setCreateBy("10");
        ProcessDefinitionDO def = new ProcessDefinitionDO()
                .setId(1).setProcessKey("process_buy").setVersion("2").setStatus("1");
        StartEvent startEvent = new StartEvent();
        startEvent.setId("start1");
        startEvent.setName("发起申请");

        List<UserSelectorVO> ccTargets = List.of(
                new UserSelectorVO().setId(12).setNickname("李四"),
                new UserSelectorVO().setId(15).setNickname("王五"));
        Map<String, Object> ccExtra = Map.of("sourceType", "MANUAL",
                "ccUserIds", List.of("12", "15"), "ccUserNames", List.of("李四", "王五"));
        when(scopeResolver.validateAndResolveStartCopyTargets(any(), eq(List.of(12, 15)), eq("10")))
                .thenReturn(ccTargets);
        when(ccRecorder.upsertInboxAndBuildExtra(7, "start1", "发起申请", "MANUAL", "10", "请知悉", ccTargets))
                .thenReturn(ccExtra);

        ProcessDefinition deployedDef = mock(ProcessDefinition.class);
        when(deployedDef.getId()).thenReturn("process_buy:2:999");
        ProcessInstance rtInst = mock(ProcessInstance.class);
        when(rtInst.getProcessInstanceId()).thenReturn("fi-7");
        ProcessInstanceQuery rtQuery = mock(ProcessInstanceQuery.class);
        when(runtimeService.createProcessInstanceQuery()).thenReturn(rtQuery);
        when(rtQuery.processInstanceId("fi-7")).thenReturn(rtQuery);
        when(rtQuery.singleResult()).thenReturn(rtInst);

        Task applyTask = mock(Task.class);
        when(applyTask.getId()).thenReturn("t-apply");
        when(applyTask.getTaskDefinitionKey()).thenReturn(ProcessConstants.SPECIAL_NODE_APPLY);
        TaskQuery taskQuery = mock(TaskQuery.class);
        when(taskService.createTaskQuery()).thenReturn(taskQuery);
        when(taskQuery.processInstanceId("fi-7")).thenReturn(taskQuery);
        when(taskQuery.list()).thenReturn(List.of(applyTask));

        when(guard.assertOwnedDraft(7, "10")).thenReturn(draft);
        when(guard.assertDefinitionPublished(1, "2")).thenReturn(def);
        when(codeGenerator.generate()).thenReturn("JB-20261214-0001");
        when(flowableFacade.getStartEvent("process_buy", "2")).thenReturn(startEvent);
        when(flowableFacade.findStartNextUserTasks("process_buy", "2")).thenReturn(List.of());
        when(candidateResolver.resolveAndValidateChooseVariables(any(), any())).thenReturn(Map.of());
        when(bpmnModelGetter.getDeployedDefinition("process_buy", "2")).thenReturn(deployedDef);
        when(runtimeService.startProcessInstanceById("process_buy:2:999", "7", Map.of())).thenReturn(rtInst);
        when(guard.resolveTaskRound(applyTask)).thenReturn(1);

        ProcessInstanceDO started = dispatcher.dispatch(dto, "10");

        assertEquals("fi-7", started.getProcessInstanceId());
        assertEquals(ProcessStatusEnum.ACTIVE.getStatus(), started.getProcessStatus());
        verify(taskService).complete("t-apply");
        verify(recorder).recordApply(started, "10");
        verify(recorder).recordNodeCopy(7, "start1", "发起申请", 1, "10", "请知悉", ccExtra);
        verify(hookDispatcher).before(any());
        verify(hookDispatcher).after(any());
    }

    @Test
    @DisplayName("CopyTaskHandler 与 ProcessCcDelegate：手动抄送零任务/表单副作用，自动抄送节点按 businessKey 落库并自增轮次")
    void copyTaskHandlerAndAutoCcDelegateRecordInboxAndHistory() {
        ProcessInstanceDO inst = new ProcessInstanceDO()
                .setId(88).setProcessDefinitionId(1).setProcessDefinitionVersion("1").setProcessInstanceId("fi-88");
        Task task = mock(Task.class);
        when(task.getId()).thenReturn("t-copy");
        when(task.getName()).thenReturn("财务审批");
        when(task.getTaskDefinitionKey()).thenReturn("u_finance");
        TaskExecutionContext ctx = new TaskExecutionContext(inst, task, 2);

        List<UserSelectorVO> targets = List.of(new UserSelectorVO().setId(20).setNickname("赵六"));
        Map<String, Object> manualExtra = Map.of("sourceType", "MANUAL",
                "ccUserIds", List.of("20"), "ccUserNames", List.of("赵六"));
        when(guard.resolveAssigneeTaskContext("t-copy", "10")).thenReturn(ctx);
        when(scopeResolver.validateAndResolveCopyTargets(eq(task), any(), eq(List.of(20)), eq("10")))
                .thenReturn(targets);
        when(ccRecorder.upsertInboxAndBuildExtra(88, "u_finance", "财务审批", "MANUAL", "10", "请知悉预算", targets))
                .thenReturn(manualExtra);

        ProcessTaskCopyDTO copyDTO = new ProcessTaskCopyDTO().setTargetUserIds(List.of(20));
        copyDTO.setTaskId("t-copy");
        copyDTO.setRemark("请知悉预算");
        dispatcher.dispatch(copyDTO, "10");

        verify(recorder).recordTaskHandle(inst, task, 2, "10", HandleTypeEnum.COPY, "请知悉预算", manualExtra);
        verifyNoInteractions(taskService, processFormService);

        // ProcessCcDelegate 自动抄送节点（退回后第 2 次进入，round 自增为 2）
        ServiceTask ccTask = new ServiceTask();
        ccTask.setId("cc_fin");
        ccTask.setName("抄送财务");
        CandidatePoolRule ccPoolRule = CandidatePoolRule.ofUsers(20);
        ExtensionElement poolEl = new ExtensionElement();
        poolEl.setName("ccPool");
        poolEl.setElementText(ccPoolRule.toJson());
        ccTask.addExtensionElement(poolEl);

        DelegateExecution exec = mock(DelegateExecution.class);
        when(exec.getCurrentFlowElement()).thenReturn(ccTask);
        when(exec.getProcessInstanceBusinessKey()).thenReturn("88");
        when(candidateResolver.resolvePoolUsers(ccPoolRule)).thenReturn(targets);
        when(processHandleInfoMapper.selectMaxRound(88, "cc_fin")).thenReturn(1);
        Map<String, Object> autoExtra = Map.of("sourceType", "AUTO",
                "ccUserIds", List.of("20"), "ccUserNames", List.of("赵六"));
        when(ccRecorder.upsertInboxAndBuildExtra(88, "cc_fin", "抄送财务", "AUTO", null, null, targets))
                .thenReturn(autoExtra);

        ccDelegate.execute(exec);

        verify(recorder).recordNodeCopy(88, "cc_fin", "抄送财务", 2, null, null, autoExtra);
        verify(guard, never()).selectByFlowableId(any());
    }

    @Test
    @DisplayName("ProcessCcRecorder：自动按用户 ID 去重、归一化空白附言并输出标准轨迹 extra")
    @SuppressWarnings("unchecked")
    void processCcRecorderDeduplicatesAndFormatsExtra() {
        ProcessCcMapper ccMapper = mock(ProcessCcMapper.class);
        ProcessCcRecorder realRecorder = new ProcessCcRecorder(ccMapper);

        assertTrue(realRecorder.upsertInboxAndBuildExtra(88, "n1", "审批", "MANUAL", "10", null, List.of()).isEmpty());
        verifyNoInteractions(ccMapper);

        List<UserSelectorVO> rawTargets = List.of(
                new UserSelectorVO().setId(12).setUsername("u12").setNickname("李四"),
                new UserSelectorVO().setId(12).setUsername("u12").setNickname("李四"),
                new UserSelectorVO().setId(15).setUsername("u15"));
        Map<String, Object> extra = realRecorder.upsertInboxAndBuildExtra(
                88, "n1", "审批", ProcessConstants.CC_SOURCE_MANUAL, "10", "   ", rawTargets);

        assertEquals("MANUAL", extra.get("sourceType"));
        assertEquals(List.of("12", "15"), extra.get("ccUserIds"));
        assertEquals(List.of("李四", "u15"), extra.get("ccUserNames"));

        verify(ccMapper).batchUpsert(argThat(rows -> rows != null
                && rows.size() == 2
                && rows.stream().allMatch(r -> r.getLastRemark() == null
                && ProcessConstants.CC_READ_UNREAD.equals(r.getReadStatus())
                && Integer.valueOf(88).equals(r.getProcessInstanceId()))));
    }

    @Test
    @DisplayName("二阶段 C 加签：前加签/后加签依次推进与归还、并加签(并行与顺序插队)及加签链拒绝权限交集校验")
    void addSignBeforeAfterParallelAndPassChainFlow() {
        ProcessInstanceDO inst = new ProcessInstanceDO()
                .setId(90).setProcessDefinitionId(1).setProcessDefinitionVersion("1").setProcessInstanceId("fi-90");
        Task task = mock(Task.class);
        when(task.getId()).thenReturn("t-as");
        when(task.getProcessInstanceId()).thenReturn("fi-90");
        when(task.getTaskDefinitionKey()).thenReturn("u_mgr");
        when(task.getExecutionId()).thenReturn("exec-as");
        TaskExecutionContext ctx = new TaskExecutionContext(inst, task, 1);

        ApprovalContext singleCtx = new ApprovalContext(
                AssigneeStrategyEnum.SPECIFIED, ApprovalModeEnum.SINGLE, null,
                CandidatePoolRule.ofUsers(10),
                BigDecimal.ONE, BigDecimal.ONE, List.of("pass", "add_sign"), null, null, null);
        when(guard.resolveAssigneeTaskContext("t-as", "10")).thenReturn(ctx);
        when(flowableFacade.getApprovalContext(task)).thenReturn(singleCtx);

        // 1. 单人节点禁止并加签
        ProcessTaskAddSignDTO badParallel = new ProcessTaskAddSignDTO()
                .setAddSignType("parallel").setTargetUserIds(List.of(12));
        badParallel.setTaskId("t-as");
        assertThrows(BaseBusinessException.class, () -> dispatcher.dispatch(badParallel, "10"));

        // 2. 前加签 [12, 15] → 写 addSignState(before, 10, [15])、切给 12、记 add_sign 轨迹
        List<UserSelectorVO> targets = List.of(
                new UserSelectorVO().setId(12).setNickname("李四"),
                new UserSelectorVO().setId(15).setNickname("王五"));
        when(scopeResolver.validateAndResolveAddSignTargets(task, singleCtx, List.of(12, 15), "10"))
                .thenReturn(targets);
        ProcessTaskAddSignDTO beforeDto = new ProcessTaskAddSignDTO()
                .setAddSignType("before").setTargetUserIds(List.of(12, 15));
        beforeDto.setTaskId("t-as");
        beforeDto.setRemark("请法务和财务先核查");
        dispatcher.dispatch(beforeDto, "10");

        AddSignState expectedState1 = new AddSignState("before", "10", List.of("15"));
        verify(taskService).setVariableLocal("t-as", ProcessConstants.VAR_TASK_ADD_SIGN_STATE, expectedState1.toJson());
        verify(taskService).setAssignee("t-as", "12");
        verify(recorder).recordTaskHandle(eq(inst), eq(task), eq(1), eq("10"), eq(HandleTypeEnum.ADD_SIGN),
                eq("请法务和财务先核查"), eq(Map.of(
                        "addSignType", "before", "fromUserId", "10",
                        "targetUserIds", List.of("12", "15"), "targetUserNames", List.of("李四", "王五"))));

        // 2.1 前加签第 1 位(12)通过 → 推进给 15，不触发 complete
        when(guard.resolveAssigneeTaskContext("t-as", "12")).thenReturn(ctx);
        when(guard.assertDefinitionNotPureDraft(1)).thenReturn(new ProcessDefinitionDO().setId(1).setProcessKey("p1"));
        when(guard.getTaskAddSignState("t-as")).thenReturn(expectedState1);
        ProcessTaskPassDTO pass12 = new ProcessTaskPassDTO();
        pass12.setTaskId("t-as");
        dispatcher.dispatch(pass12, "12");
        verify(taskService).setVariableLocal("t-as", ProcessConstants.VAR_TASK_ADD_SIGN_STATE,
                new AddSignState("before", "10", List.of()).toJson());
        verify(taskService).setAssignee("t-as", "15");
        verify(taskService, never()).complete(anyString(), anyMap());

        // 2.2 前加签链尾(15)通过 → 清理 addSignState 并归还原办理人 10
        when(guard.resolveAssigneeTaskContext("t-as", "15")).thenReturn(ctx);
        when(guard.getTaskAddSignState("t-as")).thenReturn(new AddSignState("before", "10", List.of()));
        ProcessTaskPassDTO pass15 = new ProcessTaskPassDTO();
        pass15.setTaskId("t-as");
        dispatcher.dispatch(pass15, "15");
        verify(taskService).removeVariableLocal("t-as", ProcessConstants.VAR_TASK_ADD_SIGN_STATE);
        verify(taskService).setAssignee("t-as", "10");

        // 2.3 加签链中若原节点未开启 reject，拒绝操作应被强拦截
        ProcessTaskRejectDTO rejectInAddSign = new ProcessTaskRejectDTO();
        rejectInAddSign.setTaskId("t-as");
        assertThrows(BaseBusinessException.class, () -> dispatcher.dispatch(rejectInAddSign, "15"));

        // 3. 后加签 [12] + globalFormData → 保存表单、先记 pass 再记 add_sign、切给 12
        when(guard.getTaskAddSignState("t-as")).thenReturn(null);
        List<UserSelectorVO> singleTarget = List.of(new UserSelectorVO().setId(12).setNickname("李四"));
        when(scopeResolver.validateAndResolveAddSignTargets(task, singleCtx, List.of(12), "10"))
                .thenReturn(singleTarget);
        ProcessTaskAddSignDTO afterDto = new ProcessTaskAddSignDTO()
                .setAddSignType("after").setTargetUserIds(List.of(12))
                .setGlobalFormData(Map.of("note", "ok"));
        afterDto.setTaskId("t-as");
        afterDto.setRemark("我先通过，请李四复核");
        dispatcher.dispatch(afterDto, "10");

        verify(processFormService).saveGlobalFormData(90, 1, "1", "u_mgr", Map.of("note", "ok"), "10");
        verify(recorder).recordTaskHandle(inst, task, 1, "10", HandleTypeEnum.PASS, "我先通过，请李四复核", null);
        verify(recorder).recordTaskHandle(eq(inst), eq(task), eq(1), eq("10"), eq(HandleTypeEnum.ADD_SIGN),
                eq("我先通过，请李四复核"), argThat(m -> "after".equals(m.get("addSignType"))));

        // 3.1 后加签链尾(12)通过 → 清理状态并真正 complete 任务，轨迹带 addSignType=after
        when(guard.getTaskAddSignState("t-as")).thenReturn(new AddSignState("after", "10", List.of()));
        when(flowableFacade.findNextUserTasks("p1", "1", "u_mgr")).thenReturn(List.of());
        when(candidateResolver.resolveAndAccumulateChooseVariables(eq(task), any(), any(), eq(true), eq(false)))
                .thenReturn(Map.of());
        dispatcher.dispatch(pass12, "12");
        verify(taskService).complete("t-as", Map.of());
        verify(recorder).recordTaskHandle(eq(inst), eq(task), eq(1), eq("12"), eq(HandleTypeEnum.PASS),
                isNull(), eq(Map.of("addSignType", "after", "addSignFromUserId", "10")));

        // 4. 并加签：并行会签调用 addMultiInstanceExecution；顺序会签插队并递增 nrOfInstances
        ApprovalContext parallelCtx = new ApprovalContext(
                AssigneeStrategyEnum.SPECIFIED, ApprovalModeEnum.COUNTERSIGN, null,
                CandidatePoolRule.ofUsers(10, 20),
                BigDecimal.ONE, BigDecimal.ONE, List.of("pass", "add_sign"), null, null, null);
        when(flowableFacade.getApprovalContext(task)).thenReturn(parallelCtx);
        when(scopeResolver.validateAndResolveAddSignTargets(task, parallelCtx, List.of(12), "10"))
                .thenReturn(singleTarget);
        when(runtimeService.getVariable("fi-90", ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + "u_mgr"))
                .thenReturn(List.of("10", "20"));
        ProcessTaskAddSignDTO parallelDto = new ProcessTaskAddSignDTO()
                .setAddSignType("parallel").setTargetUserIds(List.of(12));
        parallelDto.setTaskId("t-as");
        dispatcher.dispatch(parallelDto, "10");

        verify(runtimeService).addMultiInstanceExecution(
                "u_mgr", "fi-90", Map.of(ApprovalUserTaskParseHandler.ASSIGNEE_VARIABLE, "12"));
        verify(runtimeService).setVariable("fi-90", ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + "u_mgr",
                List.of("10", "20", "12"));

        // 顺序会签插队
        ApprovalContext seqCtx = new ApprovalContext(
                AssigneeStrategyEnum.SPECIFIED, ApprovalModeEnum.SEQUENTIAL_COUNTERSIGN, null,
                CandidatePoolRule.ofUsers(10, 20),
                BigDecimal.ONE, BigDecimal.ONE, List.of("pass", "add_sign"), null, null, null);
        when(flowableFacade.getApprovalContext(task)).thenReturn(seqCtx);
        when(scopeResolver.validateAndResolveAddSignTargets(task, seqCtx, List.of(12), "10"))
                .thenReturn(singleTarget);
        when(runtimeService.getVariable("exec-as", "loopCounter")).thenReturn(0);
        when(runtimeService.getVariable("fi-90", ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + "u_mgr")).thenReturn(null);
        when(runtimeService.getVariable("fi-90", ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + "u_mgr"))
                .thenReturn(List.of("10", "20"));
        Execution childExec = mock(Execution.class);
        when(childExec.getParentId()).thenReturn("mi-root-1");
        ExecutionQuery execQuery = mock(ExecutionQuery.class);
        when(runtimeService.createExecutionQuery()).thenReturn(execQuery);
        when(execQuery.executionId("exec-as")).thenReturn(execQuery);
        when(execQuery.singleResult()).thenReturn(childExec);
        when(runtimeService.getVariableLocal("mi-root-1", "nrOfInstances")).thenReturn(2);

        dispatcher.dispatch(parallelDto, "10");
        verify(runtimeService).setVariable("fi-90", ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + "u_mgr",
                List.of("10", "12", "20"));
        verify(runtimeService).setVariableLocal("mi-root-1", "nrOfInstances", 3);
    }

    @Test
    @DisplayName("Claim / Pass / Reject / Back / AutoPass 五类任务处理器全链路执行与统一记录")
    void taskHandlersExecuteThroughAbstractTemplate() {
        ProcessInstanceDO inst = new ProcessInstanceDO()
                .setId(8).setProcessDefinitionId(1).setProcessDefinitionVersion("1").setProcessInstanceId("fi-8");
        Task task = mock(Task.class);
        when(task.getId()).thenReturn("t-1");
        when(task.getTaskDefinitionKey()).thenReturn("u2");
        when(task.getAssignee()).thenReturn("10");
        TaskExecutionContext ctx = new TaskExecutionContext(inst, task, 1);

        // claim
        when(guard.resolveCandidateTaskContext("t-1", "10")).thenReturn(ctx);
        ProcessTaskClaimDTO claimDTO = new ProcessTaskClaimDTO();
        claimDTO.setTaskId("t-1");
        dispatcher.dispatch(claimDTO, "10");
        verify(taskService).claim("t-1", "10");
        verify(recorder).recordTaskHandle(inst, task, 1, "10", HandleTypeEnum.CLAIM, null, null);

        // pass
        when(guard.resolveAssigneeTaskContext("t-1", "10")).thenReturn(ctx);
        when(guard.assertDefinitionNotPureDraft(1)).thenReturn(new ProcessDefinitionDO().setId(1).setProcessKey("p1"));
        when(flowableFacade.findNextUserTasks("p1", "1", "u2")).thenReturn(List.of());
        when(candidateResolver.resolveAndAccumulateChooseVariables(eq(task), any(), any(), eq(true), eq(false)))
                .thenReturn(Map.of());
        ProcessTaskPassDTO passDTO = new ProcessTaskPassDTO();
        passDTO.setTaskId("t-1");
        passDTO.setRemark("同意");
        dispatcher.dispatch(passDTO, "10");
        verify(taskService).complete("t-1", Map.of());
        verify(recorder).recordTaskHandle(inst, task, 1, "10", HandleTypeEnum.PASS, "同意", null);

        // reject
        ProcessTaskRejectDTO rejectDTO = new ProcessTaskRejectDTO();
        rejectDTO.setTaskId("t-1");
        rejectDTO.setRemark("预算超标");
        dispatcher.dispatch(rejectDTO, "10");
        verify(runtimeService).deleteProcessInstance("fi-8", "预算超标");
        verify(recorder).recordTaskHandle(inst, task, 1, "10", HandleTypeEnum.REJECT, "预算超标", null);

        // back（返回 extra 自动交由基类落库）
        ProcessTaskBackDTO backDTO = new ProcessTaskBackDTO();
        backDTO.setTaskId("t-1");
        backDTO.setTargetNodeId("u1");
        backDTO.setRemark("请补充附件");
        when(backEngine.back(task, backDTO, inst, "10"))
                .thenReturn(new BackResult("u1", "初审", "normal", "collapse_all"));
        dispatcher.dispatch(backDTO, "10");
        verify(recorder).recordTaskHandle(eq(inst), eq(task), eq(1), eq("10"),
                eq(HandleTypeEnum.BACK), eq("请补充附件"),
                eq(Map.of("targetNodeId", "u1", "targetNodeName", "初审",
                        "returnStrategy", "normal", "backParallelPolicy", "collapse_all")));

        // autoPass
        when(guard.resolveSystemTaskContext("t-1")).thenReturn(ctx);
        autoPassHandler.execute("t-1");
        verify(taskService).complete("t-1");
        verify(recorder).recordTaskHandle(eq(inst), eq(task), eq(1), eq("10"),
                eq(HandleTypeEnum.AUTO_PASS), anyString(), isNull());

        // transfer（若残留前序已回复委派的 owner，应一并清空）
        when(task.getOwner()).thenReturn("99");
        when(scopeResolver.validateAndResolveTarget(eq(task), any(), eq(ProcessConstants.ACTION_BUTTON_TRANSFER), eq(12), eq("10")))
                .thenReturn(new UserSelectorVO().setId(12).setNickname("李四"));
        ProcessTaskTransferDTO transferDTO = new ProcessTaskTransferDTO().setTargetUserId(12);
        transferDTO.setTaskId("t-1");
        transferDTO.setRemark("休假转办");
        dispatcher.dispatch(transferDTO, "10");
        verify(taskService).setOwner("t-1", null);
        verify(taskService).setAssignee("t-1", "12");
        verify(recorder).recordTaskHandle(eq(inst), eq(task), eq(1), eq("10"),
                eq(HandleTypeEnum.TRANSFER), eq("休假转办"),
                eq(Map.of("fromUserId", "10", "toUserId", "12", "toUserName", "李四")));

        // delegate（显式覆盖 owner 为当前委派人，防 Flowable 沿用旧 owner）
        when(scopeResolver.validateAndResolveTarget(eq(task), any(), eq(ProcessConstants.ACTION_BUTTON_DELEGATE), eq(15), eq("10")))
                .thenReturn(new UserSelectorVO().setId(15).setNickname("王五"));
        ProcessTaskDelegateDTO delegateDTO = new ProcessTaskDelegateDTO().setTargetUserId(15);
        delegateDTO.setTaskId("t-1");
        delegateDTO.setRemark("协助复核");
        dispatcher.dispatch(delegateDTO, "10");
        verify(taskService).setOwner("t-1", "10");
        verify(taskService).delegateTask("t-1", "15");
        verify(recorder).recordTaskHandle(eq(inst), eq(task), eq(1), eq("10"),
                eq(HandleTypeEnum.DELEGATE), eq("协助复核"),
                eq(Map.of("fromUserId", "10", "toUserId", "15", "toUserName", "王五")));

        // resolveDelegate（保存节点表单并归还原委派人）
        when(task.getOwner()).thenReturn("10");
        when(guard.resolvePendingDelegatedTaskContext("t-1", "15")).thenReturn(ctx);
        when(userService.getDisplayNamesByIds(List.of(10))).thenReturn(Map.of(10, "张三"));
        ProcessTaskResolveDelegateDTO resolveDTO = new ProcessTaskResolveDelegateDTO()
                .setGlobalFormData(Map.of("auditNote", "OK"));
        resolveDTO.setTaskId("t-1");
        resolveDTO.setRemark("核对无误");
        dispatcher.dispatch(resolveDTO, "15");
        verify(processFormService).saveGlobalFormData(8, 1, "1", "u2", Map.of("auditNote", "OK"), "15");
        verify(taskService).resolveTask("t-1");
        verify(recorder).recordTaskHandle(eq(inst), eq(task), eq(1), eq("15"),
                eq(HandleTypeEnum.RESOLVE_DELEGATE), eq("核对无误"),
                eq(Map.of("returnToUserId", "10", "returnToUserName", "张三")));
    }

}
