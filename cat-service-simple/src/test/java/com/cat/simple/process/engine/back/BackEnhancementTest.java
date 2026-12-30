package com.cat.simple.process.engine.back;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.action.handler.PassTaskHandler;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.bpmn.BpmnModelGetter;
import com.cat.simple.process.engine.gateway.GatewayConditionEngine;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.enums.ApprovalModeEnum;
import com.cat.simple.process.enums.AssigneeStrategyEnum;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.mapper.ProcessHandleInfoMapper;
import com.cat.simple.process.model.dto.ProcessTaskBackDTO;
import com.cat.simple.process.model.dto.ProcessTaskPassDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessHandleInfoDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.model.vo.BackConfigVO;
import com.cat.simple.process.model.vo.BackTargetNodeVO;
import com.cat.simple.process.service.ProcessFormService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.EndEvent;
import org.flowable.bpmn.model.ExclusiveGateway;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.ParallelGateway;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.HistoryService;
import org.flowable.engine.ProcessEngineConfiguration;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.history.HistoricActivityInstance;
import org.flowable.engine.history.HistoricActivityInstanceQuery;
import org.flowable.engine.runtime.ChangeActivityStateBuilder;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 退回模式增强核心 L1 单元测试：覆盖直返栈、拓扑分析、网关防绕过、不可逆节点、会签 skip_approved、并行退回粒度与 PassTaskHandler 直返/降级
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("退回模式增强核心引擎单元测试")
class BackEnhancementTest {

    @Mock private ObjectProvider<RepositoryService> repositoryServiceProvider;
    @Mock private ObjectProvider<RuntimeService> runtimeServiceProvider;
    @Mock private ObjectProvider<HistoryService> historyServiceProvider;
    @Mock private ObjectProvider<TaskService> taskServiceProvider;
    @Mock private ObjectProvider<ProcessEngineConfiguration> engineConfigProvider;
    @Mock private RuntimeService runtimeService;
    @Mock private HistoryService historyService;
    @Mock private TaskService taskService;
    @Mock private FlowableFacade flowableFacade;
    @Mock private CandidateResolver candidateResolver;
    @Mock private GatewayConditionEngine gatewayConditionEngine;
    @Mock private ProcessHandleInfoMapper handleInfoMapper;

    private BpmnModelGetter bpmnModelGetter;
    private BackReturnStackManager stackManager;
    private BackGatewayGuardSupport gatewayGuardSupport;
    private BackEngine backEngine;

    @BeforeAll
    static void initMybatisCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ProcessHandleInfoDO.class);
    }

    @BeforeEach
    void setUp() {
        lenient().when(runtimeServiceProvider.getIfAvailable()).thenReturn(runtimeService);
        lenient().when(historyServiceProvider.getIfAvailable()).thenReturn(historyService);
        lenient().when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);

        bpmnModelGetter = spy(new BpmnModelGetter(repositoryServiceProvider));
        stackManager = new BackReturnStackManager(runtimeServiceProvider);
        gatewayGuardSupport = new BackGatewayGuardSupport(
                bpmnModelGetter, gatewayConditionEngine, runtimeServiceProvider, engineConfigProvider);
        backEngine = new BackEngine(
                flowableFacade, bpmnModelGetter, candidateResolver,
                historyServiceProvider, runtimeServiceProvider, taskServiceProvider,
                stackManager, gatewayGuardSupport, handleInfoMapper);
    }

    /* ========== 1. 直返栈（LIFO）与并行分支隔离 ========== */

    @Nested
    @DisplayName("BackReturnStackManager：LIFO 嵌套直返栈与分支隔离")
    class StackTests {

        @Test
        @DisplayName("多级嵌套直返 C->B->A 按 LIFO 逐级弹出 A->B->C，栈空时自动移除流程变量")
        void nestedLifoPushPeekPopAndRemoveWhenEmpty() {
            Map<String, Object> store = new HashMap<>();
            stubRuntimeVarStore(store);

            BackReturnFrame dToC = new BackReturnFrame("c", "d", "CFO", "10", true, Map.of(), null);
            BackReturnFrame cToA = new BackReturnFrame("a", "c", "财务", "20", true, Map.of(), null);

            // when: D 退 C，再 C 退 A
            stackManager.push("pi-1", dToC, true);
            stackManager.push("pi-1", cToA, true);

            // then: 先匹配并弹出 A->C，再匹配并弹出 C->D
            BackReturnFrame top1 = stackManager.peekMatching("pi-1", "a", null);
            assertThat(top1).isNotNull();
            assertThat(top1.returnToNodeId()).isEqualTo("c");
            stackManager.popMatching("pi-1", top1);

            BackReturnFrame top2 = stackManager.peekMatching("pi-1", "c", null);
            assertThat(top2).isNotNull();
            assertThat(top2.returnToNodeId()).isEqualTo("d");
            stackManager.popMatching("pi-1", top2);

            assertThat(store).doesNotContainKey(ProcessConstants.VAR_BACK_RETURN_STACK);
        }

        @Test
        @DisplayName("并行双分支 current_branch_only 互不串扰，clearBranch 仅清本分支")
        void parallelBranchesIsolateStackFrames() {
            Map<String, Object> store = new HashMap<>();
            stubRuntimeVarStore(store);

            BackReturnFrame branchA = new BackReturnFrame("b1", "b2", "分支A终审", "10", false, Map.of(), "flow_a");
            BackReturnFrame branchB = new BackReturnFrame("c1", "c2", "分支B终审", "20", false, Map.of(), "flow_b");

            stackManager.push("pi-2", branchA, false);
            stackManager.push("pi-2", branchB, false);

            assertThat(stackManager.peekMatching("pi-2", "b1", "flow_a").returnToNodeId()).isEqualTo("b2");
            assertThat(stackManager.peekMatching("pi-2", "b1", "flow_b")).isNull();

            stackManager.clearBranch("pi-2", "flow_a");
            assertThat(stackManager.peekMatching("pi-2", "b1", "flow_a")).isNull();
            assertThat(stackManager.peekMatching("pi-2", "c1", "flow_b")).isNotNull();
        }
    }

    /* ========== 2. BpmnModelGetter 拓扑分析与网关快照 ========== */

    @Nested
    @DisplayName("BpmnModelGetter & BackGatewayGuardSupport：拓扑与网关路由防绕过")
    class TopologyAndGatewayGuardTests {

        @Test
        @DisplayName("并行分支作用域能准确识别同分支节点，并在并行汇合后返回 null")
        void findParallelBranchScopeHandlesForkAndJoin() {
            BpmnModel model = buildParallelModel();

            BpmnModelGetter.ParallelBranchScope scopeB2 = bpmnModelGetter.findParallelBranchScope(model, "b2");
            assertThat(scopeB2).isNotNull();
            assertThat(scopeB2.branchEntryFlowId()).isEqualTo("f_fork_b1");
            assertThat(scopeB2.branchNodeIds()).containsExactlyInAnyOrder("b1", "b2");
            assertThat(scopeB2.branchNodeIds()).doesNotContain("applyNode", "c1");

            // 汇合网关之后不再属于任何并行分支
            assertThat(bpmnModelGetter.findParallelBranchScope(model, "afterJoin")).isNull();
        }

        @Test
        @DisplayName("StrictUpstream 带环图(Start->A->B->C->GW->A)：排除经回边绕回的下游节点")
        void strictUpstreamExcludesCycleDownstreamNodes() {
            BpmnModel model = buildCyclicModel();

            assertThat(BpmnModelGetter.collectStrictUpstreamUserTasksWithoutIrreversible(model, "nodeA")).isEmpty();
            assertThat(BpmnModelGetter.collectStrictUpstreamUserTasksWithoutIrreversible(model, "nodeB"))
                    .containsExactly("nodeA");
            assertThat(BpmnModelGetter.collectStrictUpstreamUserTasksWithoutIrreversible(model, "nodeC"))
                    .containsExactlyInAnyOrder("nodeA", "nodeB");
        }

        @Test
        @DisplayName("网关防绕过：中间排他网关出口变化时触发降级，未变化时放行直返")
        void gatewayGuardDetectsRouteChange() {
            BpmnModel model = buildExclusiveGatewayModel();
            doReturn(model).when(bpmnModelGetter).getBpmnModel("def-gw");
            when(runtimeService.getVariables("pi-gw")).thenReturn(Map.of());

            ProcessInstanceDO inst = new ProcessInstanceDO()
                    .setId(100).setProcessDefinitionId(1).setProcessDefinitionVersion("1").setProcessInstanceId("pi-gw");

            // 驳回瞬间：命中 e_small，不命中 e_big
            when(gatewayConditionEngine.evaluate(1, "1", "e_big", 100, Map.of())).thenReturn(false);
            when(gatewayConditionEngine.evaluate(1, "1", "e_small", 100, Map.of())).thenReturn(true);

            Map<String, List<String>> snapshot = gatewayGuardSupport.snapshotIntermediateGateways(
                    inst, "def-gw", "applyNode", "cfo");
            assertThat(snapshot).containsEntry("gw1", List.of("e_small"));

            // 未改表单：仍命中 e_small → 未变化
            assertThat(gatewayGuardSupport.hasGatewayRouteChanged(inst, "def-gw", snapshot)).isFalse();

            // 修改金额后：命中 e_big → 检测到路由变化，触发降级
            when(gatewayConditionEngine.evaluate(1, "1", "e_big", 100, Map.of())).thenReturn(true);
            assertThat(gatewayGuardSupport.hasGatewayRouteChanged(inst, "def-gw", snapshot)).isTrue();
        }
    }

    /* ========== 3. BackEngine 目标解析、不可逆、并行粒度与会签 skip_approved ========== */

    @Nested
    @DisplayName("BackEngine：规则强校验、不可逆截断、并行策略与会签 skip_approved")
    class BackEngineRuleTests {

        @Test
        @DisplayName("choose_on_back 未传 returnStrategy 拦截")
        void validatesChooseOnBackStrategyRequired() {
            Task task = mockTask("t-1", "pi-1", "def-1", "u2", "审批");
            ApprovalContext ctx = new ApprovalContext(
                    AssigneeStrategyEnum.RANDOM, ApprovalModeEnum.SINGLE, null, List.of("1"), List.of(), List.of(), List.of(),
                    BigDecimal.ONE, BigDecimal.ONE, List.of("pass", "back"),
                    "prev", null, "auto", "choose_on_back", true, true, List.of(), null, "collapse_all");
            when(flowableFacade.getApprovalContext(task)).thenReturn(ctx);
            when(flowableFacade.toBackConfig(ctx)).thenReturn(new BackConfigVO()
                    .setAllowBack(true).setBackType("prev")
                    .setBackReturnStrategy("choose_on_back").setBackGatewayGuard(true));

            ProcessTaskBackDTO missingStrategy = new ProcessTaskBackDTO();
            missingStrategy.setRemark("请补材料");
            assertThatThrownBy(() -> backEngine.back(task, missingStrategy, null, "10"))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessageContaining("选择重提后流转策略");
        }

        @Test
        @DisplayName("不可逆节点既禁止直接退回，也禁止跨过退回上游；availableBackTargets 自动截断")
        void irreversibleNodeBlocksTargetAndUpstreamCrossing() {
            BpmnModel model = buildLinearIrreversibleModel(); // applyNode -> pay(不可逆) -> archive
            doReturn(model).when(bpmnModelGetter).getBpmnModel("def-irr");

            Task archiveTask = mockTask("t-arch", "pi-irr", "def-irr", "archive", "归档");
            ApprovalContext archiveCtx = ApprovalContext.from((UserTask) model.getFlowElement("archive"));
            when(flowableFacade.getApprovalContext(archiveTask)).thenReturn(archiveCtx);
            when(flowableFacade.toBackConfig(archiveCtx)).thenReturn(new BackConfigVO()
                    .setAllowBack(true).setBackType("choose").setBackParallelPolicy("collapse_all"));

            stubFinishedHistory("pi-irr", List.of(
                    historicAct("pay", "财务打款"),
                    historicAct("applyNode", "申请人")
            ));
            stubActiveTasks("pi-irr", List.of(archiveTask));

            // 1. availableBackTargets 被 pay 截断为空
            List<BackTargetNodeVO> available = backEngine.getAvailableBackTargets("t-arch");
            assertThat(available).isEmpty();

            // 2. buildBackConfig 透出 backBlockedReason
            BackConfigVO config = backEngine.buildBackConfig(archiveTask);
            assertThat(config.isAllowBack()).isTrue();
            assertThat(config.getBackBlockedReason()).contains("财务打款");

            // 3. 强行请求退回到 applyNode（跨过 pay）被拦截
            ProcessTaskBackDTO crossDto = new ProcessTaskBackDTO();
            crossDto.setTargetNodeId("applyNode");
            assertThatThrownBy(() -> backEngine.back(archiveTask, crossDto, null, "10"))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessageContaining("不可逆节点");
        }

        @Test
        @DisplayName("backParallelPolicy=current_branch_only：跨分叉网关拦截，同分支内仅迁移当前执行")
        void parallelCurrentBranchOnlyBlocksCrossForkAndMovesSingleBranch() {
            BpmnModel model = buildParallelModel(); // applyNode -> pgFork -> (b1->b2, c1) -> pgJoin -> afterJoin
            doReturn(model).when(bpmnModelGetter).getBpmnModel("def-par");

            Task b2Task = mockTask("t-b2", "pi-par", "def-par", "b2", "分支B2");
            when(b2Task.getExecutionId()).thenReturn("exec-b2");
            ApprovalContext b2Ctx = new ApprovalContext(
                    AssigneeStrategyEnum.RANDOM, ApprovalModeEnum.SINGLE, null, List.of("1"), List.of(), List.of(), List.of(),
                    BigDecimal.ONE, BigDecimal.ONE, List.of("pass", "back"),
                    "choose", null, "auto", "normal", false, true, List.of(), null, "current_branch_only");
            when(flowableFacade.getApprovalContext(b2Task)).thenReturn(b2Ctx);
            when(flowableFacade.toBackConfig(b2Ctx)).thenReturn(new BackConfigVO()
                    .setAllowBack(true).setBackType("choose").setBackParallelPolicy("current_branch_only"));
            stubFinishedHistory("pi-par", List.of(
                    historicAct("b1", "分支B1"),
                    historicAct("applyNode", "申请人")
            ));

            // 跨分支退回 applyNode 明确拦截
            ProcessTaskBackDTO crossDto = new ProcessTaskBackDTO();
            crossDto.setTargetNodeId("applyNode");
            assertThatThrownBy(() -> backEngine.back(b2Task, crossDto, null, "10"))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessageContaining("仅限同分支退回");

            // 同分支内退回 b1：仅迁移 exec-b2，不调用 moveExecutionsToSingleActivityId
            TaskQuery notActiveQuery = mock(TaskQuery.class);
            TaskQuery newTaskQuery = mock(TaskQuery.class);
            when(taskService.createTaskQuery()).thenReturn(notActiveQuery, newTaskQuery);
            when(notActiveQuery.processInstanceId("pi-par")).thenReturn(notActiveQuery);
            when(notActiveQuery.taskDefinitionKey("b1")).thenReturn(notActiveQuery);
            when(notActiveQuery.count()).thenReturn(0L);
            when(newTaskQuery.processInstanceId("pi-par")).thenReturn(newTaskQuery);
            when(newTaskQuery.taskDefinitionKey("b1")).thenReturn(newTaskQuery);
            when(newTaskQuery.singleResult()).thenReturn(null);

            ChangeActivityStateBuilder stateBuilder = mock(ChangeActivityStateBuilder.class);
            when(runtimeService.createChangeActivityStateBuilder()).thenReturn(stateBuilder);
            when(stateBuilder.processInstanceId("pi-par")).thenReturn(stateBuilder);
            when(stateBuilder.moveExecutionToActivityId("exec-b2", "b1")).thenReturn(stateBuilder);

            ProcessTaskBackDTO inBranchDto = new ProcessTaskBackDTO();
            inBranchDto.setTargetNodeId("b1");
            BackResult result = backEngine.back(b2Task, inBranchDto, null, "10");

            assertThat(result.targetNodeId()).isEqualTo("b1");
            assertThat(result.backParallelPolicy()).isEqualTo("current_branch_only");
            verify(stateBuilder).moveExecutionToActivityId("exec-b2", "b1");
            verify(stateBuilder, never()).moveExecutionsToSingleActivityId(anyList(), anyString());
        }

        @Test
        @DisplayName("会签 skip_approved：剔除上一轮已通过人员并按整轮折算 passRate，全员已通自动降级")
        void countersignSkipApprovedComputesRemainingAndPassRate() {
            // 1. 纯算法校验：4人会签 passRate=1.0，3人免重审、1人待重审 → 本轮通过1人即满足
            assertThat(CandidateResolver.isPassRateMet(0, 1, 3, BigDecimal.ONE)).isFalse();
            assertThat(CandidateResolver.isPassRateMet(1, 1, 3, BigDecimal.ONE)).isTrue();
            // 4人会签 passRate=0.75，1人免重审、3人待重审 → 本轮通过1人(2/4=0.5)不够，通过2人(3/4=0.75)通过
            assertThat(CandidateResolver.isPassRateMet(1, 3, 1, new BigDecimal("0.75"))).isFalse();
            assertThat(CandidateResolver.isPassRateMet(2, 3, 1, new BigDecimal("0.75"))).isTrue();

            // 2. CandidateResolver.isCountersignCompleted 集成校验并清理变量
            DelegateExecution exec = mock(DelegateExecution.class);
            when(exec.getCurrentActivityId()).thenReturn("cs1");
            when(exec.getVariable("nrOfCompletedInstances")).thenReturn(1);
            when(exec.getVariable("nrOfInstances")).thenReturn(1);
            when(exec.getVariable(ProcessConstants.VAR_MI_PRE_APPROVED_PREFIX + "cs1")).thenReturn(3);

            CandidateResolver realResolver = new CandidateResolver(
                    repositoryServiceProvider, runtimeServiceProvider, null, null);
            assertThat(realResolver.isCountersignCompleted(exec, 1.0)).isTrue();
            verify(exec).removeVariable(ProcessConstants.VAR_MI_PRE_APPROVED_PREFIX + "cs1");

            // 3. BackEngine 退回到 skip_approved 会签节点写入 miOverrideAssignees_ 与 miPreApproved_
            BpmnModel model = buildLinearWithCountersignModel("skip_approved");
            doReturn(model).when(bpmnModelGetter).getBpmnModel("def-cs");
            Task u2 = mockTask("t-u2", "pi-cs", "def-cs", "u2", "终审");
            when(u2.getExecutionId()).thenReturn("exec-u2");
            ApprovalContext u2Ctx = ApprovalContext.from((UserTask) model.getFlowElement("u2"));
            when(flowableFacade.getApprovalContext(u2)).thenReturn(u2Ctx);
            when(flowableFacade.toBackConfig(u2Ctx)).thenReturn(new BackConfigVO()
                    .setAllowBack(true).setBackType("specific").setBackNodeId("cs1").setBackAssigneePolicy("auto"));
            when(flowableFacade.isMultiInstance("def-cs", "cs1")).thenReturn(true);
            stubFinishedHistory("pi-cs", List.of(historicAct("cs1", "会签")));

            when(runtimeService.getVariable("pi-cs", ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + "cs1"))
                    .thenReturn(List.of("10", "20", "30", "40"));
            when(handleInfoMapper.selectList(any())).thenReturn(List.of(
                    new ProcessHandleInfoDO().setId(3).setRound(1).setHandleType(HandleTypeEnum.PASS.getCode()).setHandleUser("10"),
                    new ProcessHandleInfoDO().setId(2).setRound(1).setHandleType(HandleTypeEnum.PASS.getCode()).setHandleUser("20"),
                    new ProcessHandleInfoDO().setId(1).setRound(1).setHandleType(HandleTypeEnum.BACK.getCode()).setHandleUser("30")
            ));

            TaskQuery activeCheck = mock(TaskQuery.class);
            TaskQuery allActive = mock(TaskQuery.class);
            TaskQuery afterBackQuery = mock(TaskQuery.class);
            when(taskService.createTaskQuery()).thenReturn(activeCheck, allActive, afterBackQuery);
            when(activeCheck.processInstanceId("pi-cs")).thenReturn(activeCheck);
            when(activeCheck.taskDefinitionKey("cs1")).thenReturn(activeCheck);
            when(activeCheck.count()).thenReturn(0L);
            when(allActive.processInstanceId("pi-cs")).thenReturn(allActive);
            when(allActive.list()).thenReturn(List.of(u2));
            when(afterBackQuery.processInstanceId("pi-cs")).thenReturn(afterBackQuery);
            when(afterBackQuery.taskDefinitionKey("cs1")).thenReturn(afterBackQuery);
            when(afterBackQuery.list()).thenReturn(List.of());

            ChangeActivityStateBuilder stateBuilder = mock(ChangeActivityStateBuilder.class);
            when(runtimeService.createChangeActivityStateBuilder()).thenReturn(stateBuilder);
            when(stateBuilder.processInstanceId("pi-cs")).thenReturn(stateBuilder);
            when(stateBuilder.moveExecutionToActivityId("exec-u2", "cs1")).thenReturn(stateBuilder);

            ProcessInstanceDO inst = new ProcessInstanceDO().setId(77).setProcessInstanceId("pi-cs");
            backEngine.back(u2, new ProcessTaskBackDTO(), inst, "99");

            verify(runtimeService).setVariable("pi-cs", ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + "cs1", List.of("30", "40"));
            verify(runtimeService).setVariable("pi-cs", ProcessConstants.VAR_MI_PRE_APPROVED_PREFIX + "cs1", 2);
        }

        @Test
        @DisplayName("多轮驳回防错退下游 & 兄弟并行分支不可逆不误截断 & 汇合后防并行死锁")
        void strictUpstreamAndParallelBlockSafetyInRuntime() {
            // 1. 线性多轮退回：A->B->C->D，D(不可逆)退回B后，B 的 prev 与 choose 均只看到 A，忽略下游 D/C
            BpmnModel linearModel = buildLinearFourNodeModel(); // Start->A->B->C->D(不可逆)
            doReturn(linearModel).when(bpmnModelGetter).getBpmnModel("def-4");
            Task taskB = mockTask("t-b", "pi-4", "def-4", "nodeB", "节点B");
            ApprovalContext ctxB = ApprovalContext.from((UserTask) linearModel.getFlowElement("nodeB"));
            when(flowableFacade.getApprovalContext(taskB)).thenReturn(ctxB);
            when(flowableFacade.toBackConfig(ctxB)).thenReturn(new BackConfigVO()
                    .setAllowBack(true).setBackType("prev").setBackParallelPolicy("collapse_all"));
            stubFinishedHistory("pi-4", List.of(
                    historicAct("nodeD", "节点D"),
                    historicAct("nodeC", "节点C"),
                    historicAct("nodeA", "节点A")
            ));
            TaskQuery notActiveA = mock(TaskQuery.class);
            when(taskService.createTaskQuery()).thenReturn(notActiveA);
            when(notActiveA.processInstanceId("pi-4")).thenReturn(notActiveA);
            when(notActiveA.taskDefinitionKey("nodeA")).thenReturn(notActiveA);
            when(notActiveA.count()).thenReturn(0L);

            BackConfigVO configB = backEngine.buildBackConfig(taskB);
            assertThat(configB.getBackBlockedReason()).isNull();
            assertThat(configB.getResolvedBackTarget()).isNotNull();
            assertThat(configB.getResolvedBackTarget().getNodeId()).isEqualTo("nodeA");

            // 2. 并行汇合后节点 afterJoin：prev 自动跳过并行块内的 b2/c1/b1，直指分叉前的 applyNode；直接请求 b2 报错防死锁
            BpmnModel parallelModel = buildParallelModel();
            doReturn(parallelModel).when(bpmnModelGetter).getBpmnModel("def-par-join");
            Task afterTask = mockTask("t-after", "pi-pj", "def-par-join", "afterJoin", "汇合后审批");
            ApprovalContext afterCtx = new ApprovalContext(
                    AssigneeStrategyEnum.RANDOM, ApprovalModeEnum.SINGLE, null, List.of("1"), List.of(), List.of(), List.of(),
                    BigDecimal.ONE, BigDecimal.ONE, List.of("pass", "back"),
                    "choose", null, "auto", "normal", false, true, List.of(), null, "collapse_all");
            when(flowableFacade.getApprovalContext(afterTask)).thenReturn(afterCtx);
            when(flowableFacade.toBackConfig(afterCtx)).thenReturn(new BackConfigVO()
                    .setAllowBack(true).setBackType("choose").setBackParallelPolicy("collapse_all"));
            stubFinishedHistory("pi-pj", List.of(
                    historicAct("b2", "分支B2"),
                    historicAct("c1", "分支C1"),
                    historicAct("b1", "分支B1"),
                    historicAct("applyNode", "申请人")
            ));
            stubActiveTasks("pi-pj", List.of(afterTask));

            List<BackTargetNodeVO> targets = backEngine.getAvailableBackTargets("t-after");
            assertThat(targets).extracting(BackTargetNodeVO::getNodeId).containsExactly("applyNode");

            ProcessTaskBackDTO deadlockDto = new ProcessTaskBackDTO();
            deadlockDto.setTargetNodeId("b2");
            assertThatThrownBy(() -> backEngine.back(afterTask, deadlockDto, null, "10"))
                    .isInstanceOf(BaseBusinessException.class)
                    .hasMessageContaining("并行/包容分支内部");
        }

        @Test
        @DisplayName("directReturnToNode 直返回到 skip_approved 会签节点时同步写入待重审覆写与预通过人数")
        void directReturnToCountersignAppliesSkipApproved() {
            BpmnModel model = buildLinearWithCountersignModel("skip_approved");
            doReturn(model).when(bpmnModelGetter).getBpmnModel("def-cs-dr");
            Task applyTask = mockTask("t-apply", "pi-cs-dr", "def-cs-dr", "u2", "修改节点");
            when(applyTask.getExecutionId()).thenReturn("exec-apply");
            when(flowableFacade.isMultiInstance("def-cs-dr", "cs1")).thenReturn(true);
            when(flowableFacade.isMultiInstance(applyTask)).thenReturn(false);

            TaskQuery activeCheck = mock(TaskQuery.class);
            when(taskService.createTaskQuery()).thenReturn(activeCheck);
            when(activeCheck.processInstanceId("pi-cs-dr")).thenReturn(activeCheck);
            when(activeCheck.taskDefinitionKey("cs1")).thenReturn(activeCheck);
            when(activeCheck.count()).thenReturn(0L);

            when(runtimeService.getVariable("pi-cs-dr", ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + "cs1"))
                    .thenReturn(List.of("10", "20", "30"));
            when(handleInfoMapper.selectList(any())).thenReturn(List.of(
                    new ProcessHandleInfoDO().setId(2).setRound(1).setHandleType(HandleTypeEnum.PASS.getCode()).setHandleUser("10"),
                    new ProcessHandleInfoDO().setId(1).setRound(1).setHandleType(HandleTypeEnum.BACK.getCode()).setHandleUser("20")
            ));

            ChangeActivityStateBuilder stateBuilder = mock(ChangeActivityStateBuilder.class);
            when(runtimeService.createChangeActivityStateBuilder()).thenReturn(stateBuilder);
            when(stateBuilder.processInstanceId("pi-cs-dr")).thenReturn(stateBuilder);
            when(stateBuilder.moveExecutionToActivityId("exec-apply", "cs1")).thenReturn(stateBuilder);

            ProcessInstanceDO inst = new ProcessInstanceDO().setId(88).setProcessInstanceId("pi-cs-dr");
            BackReturnFrame frame = new BackReturnFrame("u2", "cs1", "会签", "20", false, Map.of(), null);
            backEngine.directReturnToNode(applyTask, inst, frame);

            verify(runtimeService).setVariable("pi-cs-dr", ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + "cs1", List.of("20", "30"));
            verify(runtimeService).setVariable("pi-cs-dr", ProcessConstants.VAR_MI_PRE_APPROVED_PREFIX + "cs1", 1);
            verify(stateBuilder).moveExecutionToActivityId("exec-apply", "cs1");
        }
    }

    /* ========== 4. PassTaskHandler 直返消费、会签未完不早跳、网关防绕过降级 ========== */

    @Nested
    @DisplayName("PassTaskHandler：重提直返、会签完成预判与网关防绕过降级")
    class PassDirectReturnTests {

        @Mock private ProcessGuard guard;
        @Mock private HandleInfoRecorder recorder;
        @Mock private ProcessHookDispatcher hookDispatcher;
        @Mock private ProcessFormService processFormService;
        @Mock private BackEngine mockBackEngine;
        @Mock private BackReturnStackManager mockStackManager;
        @Mock private BackGatewayGuardSupport mockGatewayGuard;

        private PassTaskHandler passHandler;

        @BeforeEach
        void initHandler() {
            passHandler = new PassTaskHandler(
                    guard, recorder, hookDispatcher, taskServiceProvider, runtimeServiceProvider,
                    processFormService, flowableFacade, candidateResolver,
                    mockBackEngine, mockStackManager, mockGatewayGuard);
        }

        @Test
        @DisplayName("单实例命中直返且网关未变更：弹出栈帧、执行直返并跳过下一跳 CHOOSE 选人校验")
        void directReturnExecutesAndRecordsExtra() {
            ProcessInstanceDO inst = new ProcessInstanceDO()
                    .setId(1).setProcessDefinitionId(10).setProcessDefinitionVersion("1").setProcessInstanceId("pi-dr");
            Task task = mockTask("t-a", "pi-dr", "def-10", "applyNode", "申请人");
            TaskExecutionContext ctx = new TaskExecutionContext(inst, task, 2);
            BackReturnFrame frame = new BackReturnFrame("applyNode", "cfo", "CFO终审", "88", true, Map.of("gw1", List.of("e1")), null);

            when(guard.resolveAssigneeTaskContext("t-a", "10")).thenReturn(ctx);
            when(guard.assertDefinitionNotPureDraft(10)).thenReturn(new ProcessDefinitionDO().setId(10).setProcessKey("p10"));
            when(mockBackEngine.findPendingDirectReturnFrame(task)).thenReturn(frame);
            when(flowableFacade.isMultiInstance(task)).thenReturn(false);
            when(mockGatewayGuard.hasGatewayRouteChanged(inst, "def-10", frame.gatewayOutgoingSnapshots())).thenReturn(false);

            ProcessTaskPassDTO dto = new ProcessTaskPassDTO();
            dto.setTaskId("t-a");
            dto.setRemark("已补充附件");
            passHandler.execute(dto, "10");

            verify(mockStackManager).popMatching("pi-dr", frame);
            verify(mockBackEngine).directReturnToNode(task, inst, frame);
            verify(taskService, never()).complete(anyString(), anyMap());
            verify(candidateResolver, never()).resolveAndValidateChooseVariables(any(), any());

            @SuppressWarnings("unchecked")
            ArgumentCaptor<Map<String, Object>> extraCaptor = ArgumentCaptor.forClass(Map.class);
            verify(recorder).recordTaskHandle(eq(inst), eq(task), eq(2), eq("10"),
                    eq(HandleTypeEnum.PASS), eq("已补充附件"), extraCaptor.capture());
            assertThat(extraCaptor.getValue())
                    .containsEntry("directReturned", true)
                    .containsEntry("returnToNodeId", "cfo")
                    .containsEntry("returnToNodeName", "CFO终审");
        }

        @Test
        @DisplayName("命中网关防绕过降级：清空分支栈、走原流程 complete 并写入 directReturnDegraded 留痕")
        void gatewayChangedDegradesToNormalFlow() {
            ProcessInstanceDO inst = new ProcessInstanceDO()
                    .setId(2).setProcessDefinitionId(10).setProcessDefinitionVersion("1").setProcessInstanceId("pi-deg");
            Task task = mockTask("t-a2", "pi-deg", "def-10", "applyNode", "申请人");
            TaskExecutionContext ctx = new TaskExecutionContext(inst, task, 2);
            BackReturnFrame frame = new BackReturnFrame("applyNode", "cfo", "CFO终审", "88", true, Map.of("gw1", List.of("e1")), null);

            when(guard.resolveAssigneeTaskContext("t-a2", "10")).thenReturn(ctx);
            when(guard.assertDefinitionNotPureDraft(10)).thenReturn(new ProcessDefinitionDO().setId(10).setProcessKey("p10"));
            when(mockBackEngine.findPendingDirectReturnFrame(task)).thenReturn(frame);
            when(flowableFacade.isMultiInstance(task)).thenReturn(false);
            when(mockGatewayGuard.hasGatewayRouteChanged(inst, "def-10", frame.gatewayOutgoingSnapshots())).thenReturn(true);
            when(flowableFacade.findNextUserTasks("p10", "1", "applyNode")).thenReturn(List.of());
            when(candidateResolver.resolveAndValidateChooseVariables(any(), any())).thenReturn(Map.of());

            ProcessTaskPassDTO dto = new ProcessTaskPassDTO();
            dto.setTaskId("t-a2");
            dto.setGlobalFormData(Map.of("amount", 500000));
            passHandler.execute(dto, "10");

            verify(mockStackManager).clearBranch("pi-deg", null);
            verify(mockBackEngine, never()).directReturnToNode(any(), any(), any());
            verify(taskService).complete("t-a2", Map.of());

            @SuppressWarnings("unchecked")
            ArgumentCaptor<Map<String, Object>> extraCaptor = ArgumentCaptor.forClass(Map.class);
            verify(recorder).recordTaskHandle(eq(inst), eq(task), eq(2), eq("10"),
                    eq(HandleTypeEnum.PASS), isNull(), extraCaptor.capture());
            assertThat(extraCaptor.getValue())
                    .containsEntry("directReturnDegraded", true)
                    .containsEntry("originalReturnToNodeId", "cfo");
        }

        @Test
        @DisplayName("会签目标节点尚未达通过率时：仅完成当前子任务，绝不提前消费直返栈")
        void countersignTargetDoesNotDirectReturnPrematurely() {
            ProcessInstanceDO inst = new ProcessInstanceDO()
                    .setId(3).setProcessDefinitionId(10).setProcessDefinitionVersion("1").setProcessInstanceId("pi-mi");
            Task task = mockTask("t-mi-1", "pi-mi", "def-10", "cs1", "会签");
            when(task.getExecutionId()).thenReturn("exec-mi-1");
            TaskExecutionContext ctx = new TaskExecutionContext(inst, task, 2);
            BackReturnFrame frame = new BackReturnFrame("cs1", "cfo", "CFO终审", "88", false, Map.of(), null);

            when(guard.resolveAssigneeTaskContext("t-mi-1", "10")).thenReturn(ctx);
            when(guard.assertDefinitionNotPureDraft(10)).thenReturn(new ProcessDefinitionDO().setId(10).setProcessKey("p10"));
            when(mockBackEngine.findPendingDirectReturnFrame(task)).thenReturn(frame);
            when(flowableFacade.isMultiInstance(task)).thenReturn(true);
            when(flowableFacade.getApprovalContext(task)).thenReturn(new ApprovalContext(
                    AssigneeStrategyEnum.SPECIFIED, ApprovalModeEnum.COUNTERSIGN, null, List.of("10", "20"), List.of(), List.of(), List.of(),
                    BigDecimal.ONE, BigDecimal.ONE, List.of("pass"), null, null, null));
            // 2人全票会签，当前已完成0人，本次通过后为1人 < 2 → 不应离开节点
            when(runtimeService.getVariable("exec-mi-1", "nrOfCompletedInstances")).thenReturn(0);
            when(runtimeService.getVariable("exec-mi-1", "nrOfInstances")).thenReturn(2);
            when(runtimeService.getVariable("pi-mi", ProcessConstants.VAR_MI_PRE_APPROVED_PREFIX + "cs1")).thenReturn(null);

            ProcessTaskPassDTO dto = new ProcessTaskPassDTO();
            dto.setTaskId("t-mi-1");
            passHandler.execute(dto, "10");

            verify(taskService).complete("t-mi-1");
            verify(mockStackManager, never()).popMatching(anyString(), any());
            verify(mockBackEngine, never()).directReturnToNode(any(), any(), any());
        }
    }

    /* ========== 测试辅助构造方法 ========== */

    private void stubRuntimeVarStore(Map<String, Object> store) {
        lenient().when(runtimeService.getVariable(anyString(), eq(ProcessConstants.VAR_BACK_RETURN_STACK)))
                .thenAnswer(inv -> store.get(ProcessConstants.VAR_BACK_RETURN_STACK));
        lenient().doAnswer(inv -> {
            store.put(inv.getArgument(1), inv.getArgument(2));
            return null;
        }).when(runtimeService).setVariable(anyString(), eq(ProcessConstants.VAR_BACK_RETURN_STACK), any());
        lenient().doAnswer(inv -> {
            store.remove(inv.getArgument(1));
            return null;
        }).when(runtimeService).removeVariable(anyString(), eq(ProcessConstants.VAR_BACK_RETURN_STACK));
    }

    private Task mockTask(String id, String procInstId, String defId, String key, String name) {
        Task t = mock(Task.class);
        lenient().when(t.getId()).thenReturn(id);
        lenient().when(t.getProcessInstanceId()).thenReturn(procInstId);
        lenient().when(t.getProcessDefinitionId()).thenReturn(defId);
        lenient().when(t.getTaskDefinitionKey()).thenReturn(key);
        lenient().when(t.getName()).thenReturn(name);
        return t;
    }

    private HistoricActivityInstance historicAct(String id, String name) {
        HistoricActivityInstance h = mock(HistoricActivityInstance.class);
        lenient().when(h.getActivityId()).thenReturn(id);
        lenient().when(h.getActivityName()).thenReturn(name);
        return h;
    }

    private void stubFinishedHistory(String procInstId, List<HistoricActivityInstance> list) {
        HistoricActivityInstanceQuery q = mock(HistoricActivityInstanceQuery.class);
        lenient().when(historyService.createHistoricActivityInstanceQuery()).thenReturn(q);
        lenient().when(q.processInstanceId(procInstId)).thenReturn(q);
        lenient().when(q.activityType("userTask")).thenReturn(q);
        lenient().when(q.finished()).thenReturn(q);
        lenient().when(q.orderByHistoricActivityInstanceEndTime()).thenReturn(q);
        lenient().when(q.desc()).thenReturn(q);
        lenient().when(q.list()).thenReturn(list);
    }

    private void stubActiveTasks(String procInstId, List<Task> tasks) {
        TaskQuery q = mock(TaskQuery.class);
        lenient().when(taskService.createTaskQuery()).thenReturn(q);
        lenient().when(q.taskId(tasks.get(0).getId())).thenReturn(q);
        lenient().when(q.singleResult()).thenReturn(tasks.get(0));
        lenient().when(q.processInstanceId(procInstId)).thenReturn(q);
        lenient().when(q.list()).thenReturn(tasks);
    }

    private BpmnModel buildParallelModel() {
        BpmnModel model = new BpmnModel();
        Process p = new Process();
        p.setId("proc_par");
        StartEvent start = new StartEvent();
        start.setId("start");
        UserTask apply = userTask("applyNode", "申请人", Map.of("assigneeStrategy", "applicant_self", "approvalMode", "single"));
        ParallelGateway fork = new ParallelGateway();
        fork.setId("pgFork");
        UserTask b1 = userTask("b1", "分支B1", Map.of("assigneeStrategy", "random", "approvalMode", "single"));
        UserTask b2 = userTask("b2", "分支B2", Map.of("assigneeStrategy", "random", "approvalMode", "single"));
        UserTask c1 = userTask("c1", "分支C1", Map.of("assigneeStrategy", "random", "approvalMode", "single"));
        ParallelGateway join = new ParallelGateway();
        join.setId("pgJoin");
        UserTask after = userTask("afterJoin", "汇合后审批", Map.of("assigneeStrategy", "random", "approvalMode", "single"));
        EndEvent end = new EndEvent();
        end.setId("end");

        List.of(start, apply, fork, b1, b2, c1, join, after, end).forEach(p::addFlowElement);
        connect(p, "f0", start, apply);
        connect(p, "f1", apply, fork);
        connect(p, "f_fork_b1", fork, b1);
        connect(p, "f_b1_b2", b1, b2);
        connect(p, "f_b2_join", b2, join);
        connect(p, "f_fork_c1", fork, c1);
        connect(p, "f_c1_join", c1, join);
        connect(p, "f_join_after", join, after);
        connect(p, "f_end", after, end);
        model.addProcess(p);
        return model;
    }

    private BpmnModel buildExclusiveGatewayModel() {
        BpmnModel model = new BpmnModel();
        Process p = new Process();
        p.setId("proc_gw");
        StartEvent start = new StartEvent();
        start.setId("start");
        UserTask apply = userTask("applyNode", "申请人", Map.of("assigneeStrategy", "applicant_self", "approvalMode", "single"));
        ExclusiveGateway gw = new ExclusiveGateway();
        gw.setId("gw1");
        UserTask mgr = userTask("mgr", "经理", Map.of("assigneeStrategy", "random", "approvalMode", "single"));
        UserTask cfo = userTask("cfo", "CFO", Map.of("assigneeStrategy", "random", "approvalMode", "single"));
        EndEvent end = new EndEvent();
        end.setId("end");

        List.of(start, apply, gw, mgr, cfo, end).forEach(p::addFlowElement);
        connect(p, "e0", start, apply);
        connect(p, "e1", apply, gw);
        SequenceFlow eBig = connect(p, "e_big", gw, mgr);
        eBig.setConditionExpression("${gatewayConditionEvaluator.evaluate(execution, 'gw1', 'e_big')}");
        SequenceFlow eSmall = connect(p, "e_small", gw, cfo);
        eSmall.setConditionExpression("${gatewayConditionEvaluator.evaluate(execution, 'gw1', 'e_small')}");
        connect(p, "e_m_c", mgr, cfo);
        connect(p, "e_end", cfo, end);
        model.addProcess(p);
        return model;
    }

    private BpmnModel buildLinearIrreversibleModel() {
        BpmnModel model = new BpmnModel();
        Process p = new Process();
        p.setId("proc_irr");
        UserTask apply = userTask("applyNode", "申请人", Map.of("assigneeStrategy", "applicant_self", "approvalMode", "single"));
        UserTask pay = userTask("pay", "财务打款", Map.of("assigneeStrategy", "random", "approvalMode", "single", "backTargetAllowed", "false"));
        UserTask archive = userTask("archive", "归档", Map.of("assigneeStrategy", "random", "approvalMode", "single", "backType", "choose", "actionButtons", "pass,back"));
        List.of(apply, pay, archive).forEach(p::addFlowElement);
        connect(p, "f1", apply, pay);
        connect(p, "f2", pay, archive);
        model.addProcess(p);
        return model;
    }

    private BpmnModel buildLinearWithCountersignModel(String miPolicy) {
        BpmnModel model = new BpmnModel();
        Process p = new Process();
        p.setId("proc_cs");
        UserTask cs = userTask("cs1", "会签", Map.of(
                "assigneeStrategy", "specified", "approvalMode", "countersign", "passRate", "1.00", "backMultiInstancePolicy", miPolicy));
        UserTask u2 = userTask("u2", "终审", Map.of(
                "assigneeStrategy", "random", "approvalMode", "single", "backType", "specific", "backNodeId", "cs1", "actionButtons", "pass,back"));
        List.of(cs, u2).forEach(p::addFlowElement);
        connect(p, "f1", cs, u2);
        model.addProcess(p);
        return model;
    }

    private BpmnModel buildCyclicModel() {
        BpmnModel model = new BpmnModel();
        Process p = new Process();
        p.setId("proc_cycle");
        StartEvent start = new StartEvent();
        start.setId("start");
        UserTask a = userTask("nodeA", "节点A", Map.of("assigneeStrategy", "applicant_self", "approvalMode", "single"));
        UserTask b = userTask("nodeB", "节点B", Map.of("assigneeStrategy", "random", "approvalMode", "single"));
        UserTask c = userTask("nodeC", "节点C", Map.of("assigneeStrategy", "random", "approvalMode", "single"));
        ExclusiveGateway gw = new ExclusiveGateway();
        gw.setId("gwLoop");
        EndEvent end = new EndEvent();
        end.setId("end");
        List.of(start, a, b, c, gw, end).forEach(p::addFlowElement);
        connect(p, "f0", start, a);
        connect(p, "f1", a, b);
        connect(p, "f2", b, c);
        connect(p, "f3", c, gw);
        connect(p, "f_loop", gw, a);
        connect(p, "f_end", gw, end);
        model.addProcess(p);
        return model;
    }

    private BpmnModel buildLinearFourNodeModel() {
        BpmnModel model = new BpmnModel();
        Process p = new Process();
        p.setId("proc_4");
        StartEvent start = new StartEvent();
        start.setId("start");
        UserTask a = userTask("nodeA", "节点A", Map.of("assigneeStrategy", "applicant_self", "approvalMode", "single"));
        UserTask b = userTask("nodeB", "节点B", Map.of("assigneeStrategy", "random", "approvalMode", "single", "backType", "prev", "actionButtons", "pass,back"));
        UserTask c = userTask("nodeC", "节点C", Map.of("assigneeStrategy", "random", "approvalMode", "single"));
        UserTask d = userTask("nodeD", "节点D", Map.of("assigneeStrategy", "random", "approvalMode", "single", "backTargetAllowed", "false"));
        EndEvent end = new EndEvent();
        end.setId("end");
        List.of(start, a, b, c, d, end).forEach(p::addFlowElement);
        connect(p, "f0", start, a);
        connect(p, "f1", a, b);
        connect(p, "f2", b, c);
        connect(p, "f3", c, d);
        connect(p, "f4", d, end);
        model.addProcess(p);
        return model;
    }

    private UserTask userTask(String id, String name, Map<String, String> exts) {
        UserTask ut = new UserTask();
        ut.setId(id);
        ut.setName(name);
        exts.forEach((k, v) -> {
            ExtensionElement el = new ExtensionElement();
            el.setName(k);
            el.setElementText(v);
            ut.addExtensionElement(el);
        });
        return ut;
    }

    private SequenceFlow connect(Process p, String id, FlowNode src, FlowNode tgt) {
        SequenceFlow sf = new SequenceFlow(src.getId(), tgt.getId());
        sf.setId(id);
        p.addFlowElement(sf);
        src.getOutgoingFlows().add(sf);
        tgt.getIncomingFlows().add(sf);
        return sf;
    }

}
