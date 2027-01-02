package com.cat.simple.process.engine.approval;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.enums.ApprovalModeEnum;
import com.cat.simple.process.enums.AssigneeStrategyEnum;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.vo.CandidatePoolPreviewVO;
import com.cat.simple.process.model.vo.NextUserTaskInfoVO;
import com.cat.simple.system.constant.OrgConstants;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.OrgService;
import com.cat.simple.system.service.UserService;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("审批解析器与候选人解析器单元测试")
class CandidateResolverAndApprovalTest {

    @Mock
    private ObjectProvider<RepositoryService> repositoryServiceProvider;
    @Mock
    private ObjectProvider<RuntimeService> runtimeServiceProvider;
    @Mock
    private RuntimeService runtimeService;
    @Mock
    private ProcessInstanceMapper processInstanceMapper;
    @Mock
    private UserService userService;
    @Mock
    private OrgService orgService;

    private CandidateResolver candidateResolver;
    private final ApprovalUserTaskParseHandler parseHandler = new ApprovalUserTaskParseHandler();

    @BeforeEach
    void setUp() {
        lenient().when(runtimeServiceProvider.getIfAvailable()).thenReturn(runtimeService);
        candidateResolver = new CandidateResolver(
                repositoryServiceProvider, runtimeServiceProvider, processInstanceMapper, userService, orgService);
    }

    @Test
    @DisplayName("ApprovalUserTaskParseHandler：按 approvalMode 4 分支正确转译（会签/或签/单实例/认领）")
    void parseHandlerTranslatesApprovalModes() {
        UserTask countersign = userTaskWith("t1", "specified", "countersign", "0.6");
        parseHandler.parse(null, countersign);
        assertNotNull(countersign.getLoopCharacteristics());
        assertFalse(countersign.getLoopCharacteristics().isSequential());
        assertTrue(countersign.getLoopCharacteristics().getCompletionCondition().contains("0.6"));
        assertEquals(1, countersign.getTaskListeners().size());

        UserTask orSign = userTaskWith("t2", "specified", "or_sign", null);
        parseHandler.parse(null, orSign);
        assertNotNull(orSign.getLoopCharacteristics());
        assertEquals("${nrOfCompletedInstances >= 1}", orSign.getLoopCharacteristics().getCompletionCondition());

        UserTask claim = userTaskWith("t3", "specified", "claim", null);
        parseHandler.parse(null, claim);
        assertEquals(List.of(ApprovalUserTaskParseHandler.CANDIDATE_USERS_EXPRESSION), claim.getCandidateUsers());

        UserTask chooseSingle = userTaskWith("t4", "prev_choose", "single", null);
        parseHandler.parse(null, chooseSingle);
        assertEquals(ApprovalUserTaskParseHandler.SINGLE_ASSIGNEE_EXPRESSION, chooseSingle.getAssignee());

        UserTask specifiedSingle = userTaskWith("t5", "specified", "single", null);
        parseHandler.parse(null, specifiedSingle);
        assertEquals(ApprovalUserTaskParseHandler.SINGLE_ASSIGNEE_EXPRESSION, specifiedSingle.getAssignee());

        UserTask seqCountersign = userTaskWith("t_seq", "specified", "sequential_countersign", "0.5");
        parseHandler.parse(null, seqCountersign);
        assertNotNull(seqCountersign.getLoopCharacteristics());
        assertTrue(seqCountersign.getLoopCharacteristics().isSequential());
        // 顺序会签忽略 passRate，固定全员 100% 通过
        assertTrue(seqCountersign.getLoopCharacteristics().getCompletionCondition().contains("1)"));

        // 非法正交组合解析为 null，parse 不挂载任务监听器
        UserTask illegal = userTaskWith("t6", "applicant_self", "countersign", null);
        assertNull(ApprovalContext.from(illegal));
        parseHandler.parse(null, illegal);
        assertTrue(illegal.getTaskListeners().isEmpty());
        assertNull(ApprovalContext.from(userTaskWith("t7", "applicant_self", "sequential_countersign", null)));
    }

    @Test
    @DisplayName("CandidateResolver：策略组交集(含子部门与同维双角色交集)、组间保序并集、1人多部门排除差集与实时预览")
    void evaluateStrategyGroupsIntersectionSubDeptExcludeAndPreview() {
        // 组1: 部门 10(含子部门 -> [10, 101]) ∩ 角色 2(主管) ∩ 角色 5(审计)  -> 交集仅命中 [20, 30]
        // 组2: 指定用户 [50, 20, 40] -> 保序 [50, 20, 40]（20 已在组1出现，锁定组1顺位）
        // 排除: 部门 99(实习部，含用户 30 — 即使 30 同时隶属部门 101 也必须整人排除) + 用户 40
        CandidatePoolRule pool = new CandidatePoolRule(
                List.of(
                        new CandidatePoolRule.RuleGroup(List.of(
                                new CandidatePoolRule.RuleItem(CandidatePoolRule.TYPE_DEPT, List.of(10), true),
                                new CandidatePoolRule.RuleItem(CandidatePoolRule.TYPE_ROLE, List.of(2)),
                                new CandidatePoolRule.RuleItem(CandidatePoolRule.TYPE_ROLE, List.of(5))
                        )),
                        new CandidatePoolRule.RuleGroup(List.of(
                                new CandidatePoolRule.RuleItem(CandidatePoolRule.TYPE_USER, List.of(50, 20, 40))
                        ))
                ),
                List.of(
                        new CandidatePoolRule.RuleItem(CandidatePoolRule.TYPE_DEPT, List.of(99), false),
                        new CandidatePoolRule.RuleItem(CandidatePoolRule.TYPE_USER, List.of(40))
                )
        );
        ApprovalContext ctx = new ApprovalContext(
                AssigneeStrategyEnum.SPECIFIED, ApprovalModeEnum.SEQUENTIAL_COUNTERSIGN, null,
                pool, null, null, List.of(), null, null, null);

        when(orgService.mapSubTreeOrgIds(any())).thenReturn(Map.of(10, List.of(10, 101)));
        when(userService.getDisplayNamesByIds(any())).thenReturn(Map.of(50, "u50", 20, "u20", 40, "u40"));
        when(userService.mapActiveUserIdsByOrgIds(any())).thenReturn(Map.of(
                10, List.of(10, 20),
                101, List.of(30),
                99, List.of(30, 99)
        ));
        when(userService.mapActiveUserIdsByRoleIds(any())).thenReturn(Map.of(
                2, List.of(10, 20, 30),
                5, List.of(20, 30, 88)
        ));
        when(userService.selectorInitByIds(List.of(20, 50)))
                .thenReturn(List.of(selector(50, "u50"), selector(20, "u20")));

        // 1. listCandidateUsersWithoutApplicant 严格保留「组1(20) → 组2(50)」顺序，30 和 40 被排除
        List<UserSelectorVO> result = candidateResolver.listCandidateUsersWithoutApplicant(ctx);
        assertEquals(List.of(20, 50), result.stream().map(UserSelectorVO::getId).toList());

        // 2. previewPool 输出精确统计：total=2, groupCounts=[2, 3], excludedCount=2, truncated=false
        CandidatePoolPreviewVO preview = candidateResolver.previewPool(pool);
        assertEquals(2, preview.getTotal());
        assertEquals(List.of(2, 3), preview.getGroupCounts());
        assertEquals(2, preview.getExcludedCount());
        assertFalse(preview.isTruncated());
        assertEquals(List.of(20, 50), preview.getUsers().stream().map(UserSelectorVO::getId).toList());

        // 3. 超过 50 人时预览自动截断为前 50 人并标记 truncated=true
        List<Integer> fiftyFive = new ArrayList<>();
        Map<Integer, String> fiftyFiveNames = new java.util.HashMap<>();
        List<UserSelectorVO> firstFiftyVos = new ArrayList<>();
        for (int i = 1; i <= 55; i++) {
            fiftyFive.add(i);
            fiftyFiveNames.put(i, "u" + i);
            if (i <= 50) {
                firstFiftyVos.add(selector(i, "u" + i));
            }
        }
        when(userService.getDisplayNamesByIds(any())).thenReturn(fiftyFiveNames);
        when(userService.selectorInitByIds(fiftyFive.subList(0, 50))).thenReturn(firstFiftyVos);
        CandidatePoolPreviewVO bigPreview = candidateResolver.previewPool(
                CandidatePoolRule.singleRule(CandidatePoolRule.TYPE_USER, fiftyFive));
        assertEquals(55, bigPreview.getTotal());
        assertTrue(bigPreview.isTruncated());
        assertEquals(50, bigPreview.getUsers().size());

        // 4. CandidatePoolRule 严格解析与结构校验边界（拒绝浮点 ID、非对象输入、超组数上限与非法排除）
        assertThrows(IllegalArgumentException.class, () -> CandidatePoolRule.parseRawStrict("not-a-json"));
        assertThrows(IllegalArgumentException.class, () -> CandidatePoolRule.parseRawStrict(
                Map.of("groups", List.of(Map.of("rules", List.of(Map.of("type", "user", "ids", List.of(10.5))))))));
        List<CandidatePoolRule.RuleGroup> tooManyGroups = new ArrayList<>();
        for (int i = 0; i < CandidatePoolRule.MAX_GROUPS + 1; i++) {
            tooManyGroups.add(new CandidatePoolRule.RuleGroup(
                    List.of(new CandidatePoolRule.RuleItem(CandidatePoolRule.TYPE_USER, List.of(1)))));
        }
        assertFalse(new CandidatePoolRule(tooManyGroups, List.of()).validateStructure("").isEmpty());
        assertFalse(new CandidatePoolRule(
                List.of(new CandidatePoolRule.RuleGroup(List.of(new CandidatePoolRule.RuleItem(CandidatePoolRule.TYPE_USER, List.of(1))))),
                List.of(new CandidatePoolRule.RuleItem(CandidatePoolRule.TYPE_DEPT, List.of(-1))))
                .validateStructure("").isEmpty());
    }

    @Test
    @DisplayName("CandidateResolver：校验 PREV_CHOOSE 单选/多选与候选池越权")
    void validateChooseSingleAndMultiple() {
        CandidatePoolRule singlePool = new CandidatePoolRule(List.of(
                new CandidatePoolRule.RuleGroup(List.of(new CandidatePoolRule.RuleItem(CandidatePoolRule.TYPE_USER, List.of(10)))),
                new CandidatePoolRule.RuleGroup(List.of(new CandidatePoolRule.RuleItem(CandidatePoolRule.TYPE_ROLE, List.of(2)))),
                new CandidatePoolRule.RuleGroup(List.of(new CandidatePoolRule.RuleItem(CandidatePoolRule.TYPE_DEPT, List.of(3))))
        ), List.of());
        UserTask chooseSingle = userTaskWith("u_choose_single", "prev_choose", "single", null);
        addExt(chooseSingle, "candidatePool", singlePool.toJson());

        UserTask chooseMulti = userTaskWith("u_choose_multi", "prev_choose", "countersign", null);
        addExt(chooseMulti, "candidatePool", CandidatePoolRule.ofUsers(10, 20).toJson());

        when(userService.getDisplayNamesByIds(any())).thenReturn(Map.of(10, "u10", 20, "u20"));
        when(userService.mapActiveUserIdsByRoleIds(any())).thenReturn(Map.of(2, List.of(10, 20)));
        when(userService.mapActiveUserIdsByOrgIds(any())).thenReturn(Map.of(3, List.of(30)));

        Map<String, Object> vars = candidateResolver.resolveAndValidateChooseVariables(
                List.of(chooseSingle, chooseMulti),
                Map.of("u_choose_single", List.of(20), "u_choose_multi", List.of(20, 10)));
        assertEquals(List.of(20), vars.get(ProcessConstants.VAR_CHOOSE_PREFIX + "u_choose_single"));
        assertFalse(vars.containsKey(ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + "u_choose_single"));
        assertEquals(List.of(20, 10), vars.get(ProcessConstants.VAR_CHOOSE_PREFIX + "u_choose_multi"));
        assertTrue(vars.containsKey(ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + "u_choose_multi"));
        assertNull(vars.get(ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + "u_choose_multi"));

        // 未选人报错且不 NPE
        assertThrows(BaseBusinessException.class,
                () -> candidateResolver.resolveAndValidateChooseVariables(List.of(chooseSingle), null));
        // 单选节点选多人报错
        assertThrows(BaseBusinessException.class,
                () -> candidateResolver.resolveAndValidateChooseVariables(List.of(chooseSingle),
                        Map.of("u_choose_single", List.of(10, 20))));
        // 越界选人报错
        assertThrows(BaseBusinessException.class,
                () -> candidateResolver.resolveAndValidateChooseVariables(List.of(chooseSingle),
                        Map.of("u_choose_single", List.of(999))));
    }

    @Test
    @DisplayName("CandidateResolver：SPECIFIED+SINGLE / PREV_CHOOSE+SINGLE 解析及多实例重选刷新缓存")
    void resolveSingleAssigneeAndMultiChooseReSelection() {
        UserTask specifiedSingle = userTaskWith("u_spec_single", "specified", "single", null);
        addExt(specifiedSingle, "candidatePool", CandidatePoolRule.ofUsers(10).toJson());

        UserTask chooseSingle = userTaskWith("u_choose_single", "prev_choose", "single", null);
        addExt(chooseSingle, "candidatePool", CandidatePoolRule.ofUsers(10, 20).toJson());

        UserTask chooseMulti = userTaskWith("u_choose_multi", "prev_choose", "countersign", null);
        addExt(chooseMulti, "candidatePool", CandidatePoolRule.ofUsers(10, 20, 30).toJson());

        Process process = new Process();
        process.setId("proc_test");
        process.addFlowElement(specifiedSingle);
        process.addFlowElement(chooseSingle);
        process.addFlowElement(chooseMulti);
        BpmnModel model = new BpmnModel();
        model.addProcess(process);

        RepositoryService repositoryService = mock(RepositoryService.class);
        when(repositoryServiceProvider.getIfAvailable()).thenReturn(repositoryService);
        when(repositoryService.getBpmnModel("def-1")).thenReturn(model);

        when(userService.getDisplayNamesByIds(any())).thenReturn(Map.of(10, "u10", 20, "u20", 30, "u30"));

        DelegateExecution execSpec = mock(DelegateExecution.class);
        when(execSpec.getProcessDefinitionId()).thenReturn("def-1");
        when(execSpec.getCurrentActivityId()).thenReturn("u_spec_single");
        when(execSpec.getProcessInstanceId()).thenReturn("pi-1");
        assertEquals("10", candidateResolver.resolveSingleAssignee(execSpec));

        DelegateExecution execChooseSingle = mock(DelegateExecution.class);
        when(execChooseSingle.getProcessDefinitionId()).thenReturn("def-1");
        when(execChooseSingle.getCurrentActivityId()).thenReturn("u_choose_single");
        when(execChooseSingle.getProcessInstanceId()).thenReturn("pi-1");
        when(execChooseSingle.getVariable(ProcessConstants.VAR_CHOOSE_PREFIX + "u_choose_single"))
                .thenReturn(List.of(20));
        assertEquals("20", candidateResolver.resolveSingleAssignee(execChooseSingle));

        // 模拟退回重选后 cachedAssignees_ 被置为 null，resolveAssignees 应采用新选择名单并写回 ArrayList 缓存
        DelegateExecution execChooseMulti = mock(DelegateExecution.class);
        when(execChooseMulti.getProcessDefinitionId()).thenReturn("def-1");
        when(execChooseMulti.getCurrentActivityId()).thenReturn("u_choose_multi");
        when(execChooseMulti.getProcessInstanceId()).thenReturn("pi-1");
        when(execChooseMulti.getVariable(ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + "u_choose_multi"))
                .thenReturn(null);
        when(execChooseMulti.getVariable(ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + "u_choose_multi"))
                .thenReturn(null);
        when(execChooseMulti.getVariable(ProcessConstants.VAR_CHOOSE_PREFIX + "u_choose_multi"))
                .thenReturn(List.of(30, 10));

        List<String> resolved = candidateResolver.resolveAssignees(execChooseMulti);
        assertEquals(List.of("30", "10"), resolved);
        verify(execChooseMulti).setVariable(
                ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + "u_choose_multi",
                new ArrayList<>(List.of("30", "10")));

        // 顺序会签 skip_approved：miOverrideAssignees_ 在 resolveAssignees 时保留，待 isCountersignCompleted 完成时才清理
        DelegateExecution execOverride = mock(DelegateExecution.class);
        when(execOverride.getProcessDefinitionId()).thenReturn("def-1");
        when(execOverride.getCurrentActivityId()).thenReturn("u_choose_multi");
        when(execOverride.getVariable(ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + "u_choose_multi"))
                .thenReturn(List.of("20", "30"));
        assertEquals(List.of("20", "30"), candidateResolver.resolveAssignees(execOverride));
        verify(execOverride, never()).removeVariable(ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + "u_choose_multi");

        when(execOverride.getVariable("nrOfCompletedInstances")).thenReturn(2);
        when(execOverride.getVariable("nrOfInstances")).thenReturn(2);
        when(execOverride.getVariable(ProcessConstants.VAR_MI_PRE_APPROVED_PREFIX + "u_choose_multi")).thenReturn(1);
        assertTrue(candidateResolver.isCountersignCompleted(execOverride, 1.0));
        verify(execOverride).removeVariable(ProcessConstants.VAR_MI_PRE_APPROVED_PREFIX + "u_choose_multi");
        verify(execOverride).removeVariable(ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + "u_choose_multi");
    }

    @Test
    @DisplayName("TaskAssigneeScopeResolver：覆盖 4 档范围校验、多部门并集与弹窗候选人剔重")
    @SuppressWarnings("unchecked")
    void taskAssigneeScopeResolverValidatesFourScopesAndFiltersCandidates() {
        FlowableFacade facade = mock(FlowableFacade.class);
        OrgService orgService = mock(OrgService.class);
        ObjectProvider<TaskService> taskServiceProvider = mock(ObjectProvider.class);
        TaskService taskService = mock(TaskService.class);
        when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);

        TaskAssigneeScopeResolver scopeResolver = new TaskAssigneeScopeResolver(
                candidateResolver, facade, userService, orgService, taskServiceProvider, runtimeServiceProvider);

        Task task = mock(Task.class);
        when(task.getId()).thenReturn("t-scope-1");
        when(task.getExecutionId()).thenReturn("exec-scope-1");
        when(task.getProcessInstanceId()).thenReturn("pi-1");
        when(task.getTaskDefinitionKey()).thenReturn("u1");
        when(runtimeService.getVariable("exec-scope-1", "loopCounter")).thenReturn(0);
        when(runtimeService.getVariable("pi-1", ProcessConstants.VAR_MI_OVERRIDE_ASSIGNEES_PREFIX + "u1")).thenReturn(null);
        when(runtimeService.getVariable("pi-1", ProcessConstants.VAR_CACHE_ASSIGNEES_PREFIX + "u1"))
                .thenReturn(List.of("10", "50"));

        Task sibling = mock(Task.class);
        when(sibling.getAssignee()).thenReturn("20");
        when(sibling.getDelegationState()).thenReturn(DelegationState.PENDING);
        when(sibling.getOwner()).thenReturn("30");
        TaskQuery siblingQuery = mock(TaskQuery.class);
        when(taskService.createTaskQuery()).thenReturn(siblingQuery);
        when(siblingQuery.processInstanceId("pi-1")).thenReturn(siblingQuery);
        when(siblingQuery.taskDefinitionKey("u1")).thenReturn(siblingQuery);
        when(siblingQuery.list()).thenReturn(List.of(sibling));

        UserTask ut = userTaskWith("u1", "specified", "sequential_countersign", null);
        addExt(ut, "candidatePool", CandidatePoolRule.ofUsers(10, 20, 30, 40).toJson());
        addExt(ut, "actionButtons", "pass,transfer,delegate");
        addExt(ut, "transferScope", "specified");
        addExt(ut, "transferPool", CandidatePoolRule.ofUsers(10, 20, 30, 40, 50).toJson());
        addExt(ut, "delegateScope", "same_org");
        ApprovalContext ctx = ApprovalContext.from(ut);

        when(userService.getDisplayNamesByIds(any())).thenReturn(Map.of(
                10, "u10", 20, "u20", 30, "u30", 40, "u40", 50, "u50"));
        when(userService.selectorInitByIds(List.of(10, 20, 30, 40, 50))).thenReturn(List.of(
                selector(10, "u10"), selector(20, "u20"), selector(30, "u30"),
                selector(40, "u40"), selector(50, "u50")));

        // 弹窗懒加载应自动剔除当前办理人 10、同会签活跃受托人 20、同会签 PENDING 原委派人 30 及顺序会签后续待审人 50
        List<UserSelectorVO> candidates = scopeResolver.listActionCandidates(task, ctx, "transfer", "10");
        assertEquals(List.of(40), candidates.stream().map(UserSelectorVO::getId).toList());

        // 同会签已有活跃待办人 20 禁止转办
        assertThrows(BaseBusinessException.class,
                () -> scopeResolver.validateAndResolveTarget(task, ctx, "transfer", 20, "10"));
        // 不能转办给自己
        assertThrows(BaseBusinessException.class,
                () -> scopeResolver.validateAndResolveTarget(task, ctx, "transfer", 10, "10"));

        // same_org 多部门并集含子部门校验
        UserSelectorVO userInSubOrg = selector(60, "u60").setOrgIds(List.of(102));
        UserSelectorVO userOutside = selector(61, "u61").setOrgIds(List.of(999));
        when(userService.selectorInitByIds(List.of(60))).thenReturn(List.of(userInSubOrg));
        when(userService.selectorInitByIds(List.of(61))).thenReturn(List.of(userOutside));
        when(orgService.listSubTreeOrgIds(List.of(10, 20))).thenReturn(List.of(10, 101, 102, 20));

        LoginUser multiOrgUser = new LoginUser().setUserId(10).setOrgIds(List.of(OrgConstants.ROOT_PARENT_ID, 10, 20));
        UserSelectorVO resolved = SecurityUtils.runWithLoginUser(multiOrgUser,
                () -> scopeResolver.validateAndResolveTarget(task, ctx, "delegate", 60, "10"));
        assertEquals(60, resolved.getId());

        assertThrows(BaseBusinessException.class, () -> SecurityUtils.runWithLoginUser(multiOrgUser,
                () -> scopeResolver.validateAndResolveTarget(task, ctx, "delegate", 61, "10")));

        // 抄送 action="copy"：仅剔除本人（不剔除同会签审批人 20/30），且允许 applyNode
        ut.getExtensionElements().remove("actionButtons");
        addExt(ut, "actionButtons", "pass,transfer,delegate,copy");
        addExt(ut, "copyScope", "specified");
        addExt(ut, "copyPool", CandidatePoolRule.ofUsers(10, 20, 30, 40, 50).toJson());
        ApprovalContext copyCtx = ApprovalContext.from(ut);
        List<UserSelectorVO> copyCandidates = scopeResolver.listActionCandidates(task, copyCtx, "copy", "10");
        assertEquals(List.of(20, 30, 40, 50), copyCandidates.stream().map(UserSelectorVO::getId).toList());

        when(userService.selectorInitByIds(List.of(20, 40))).thenReturn(List.of(selector(20, "u20"), selector(40, "u40")));
        List<UserSelectorVO> copyTargets = scopeResolver.validateAndResolveCopyTargets(task, copyCtx, List.of(20, 40, 20), "10");
        assertEquals(List.of(20, 40), copyTargets.stream().map(UserSelectorVO::getId).toList());
        assertThrows(BaseBusinessException.class,
                () -> scopeResolver.validateAndResolveCopyTargets(task, copyCtx, List.of(10), "10"));

        // applyNode 允许执行 copy，但仍禁止执行 transfer
        Task applyTask = mock(Task.class);
        when(applyTask.getTaskDefinitionKey()).thenReturn(ProcessConstants.SPECIAL_NODE_APPLY);
        assertThrows(BaseBusinessException.class,
                () -> scopeResolver.validateAndResolveTarget(applyTask, copyCtx, "transfer", 40, "10"));
        assertEquals(2, scopeResolver.validateAndResolveCopyTargets(applyTask, copyCtx, List.of(20, 40), "10").size());

        // startEvent 发起抄送：懒加载排除本人、校验多目标与关闭拦截
        StartEvent startEvent = new StartEvent();
        startEvent.setId("start1");
        ExtensionElement allowEl = new ExtensionElement();
        allowEl.setName("allowCopy");
        allowEl.setElementText("true");
        ExtensionElement scopeEl = new ExtensionElement();
        scopeEl.setName("copyScope");
        scopeEl.setElementText("specified");
        ExtensionElement poolEl = new ExtensionElement();
        poolEl.setName("copyPool");
        poolEl.setElementText(CandidatePoolRule.ofUsers(10, 20, 40).toJson());
        startEvent.addExtensionElement(allowEl);
        startEvent.addExtensionElement(scopeEl);
        startEvent.addExtensionElement(poolEl);
        ApprovalContext.StartCopyConfig startCfg = ApprovalContext.StartCopyConfig.from(startEvent);

        when(userService.selectorInitByIds(List.of(10, 20, 40)))
                .thenReturn(List.of(selector(10, "u10"), selector(20, "u20"), selector(40, "u40")));
        List<UserSelectorVO> startCands = scopeResolver.listStartCopyCandidates(startCfg, "10");
        assertEquals(List.of(20, 40), startCands.stream().map(UserSelectorVO::getId).toList());
        assertEquals(List.of(20, 40), scopeResolver.validateAndResolveStartCopyTargets(startCfg, List.of(20, 40), "10")
                .stream().map(UserSelectorVO::getId).toList());
        assertThrows(BaseBusinessException.class,
                () -> scopeResolver.validateAndResolveStartCopyTargets(ApprovalContext.StartCopyConfig.DISABLED, List.of(20), "10"));

        // 加签 action="add_sign"：剔除本人、同会签活跃人 20/30 及顺序会签后续人员 50，且在加签链中禁止查询候选人
        ut.getExtensionElements().remove("actionButtons");
        addExt(ut, "actionButtons", "pass,transfer,delegate,copy,add_sign");
        addExt(ut, "addSignScope", "specified");
        addExt(ut, "addSignPool", CandidatePoolRule.ofUsers(10, 20, 30, 40, 50).toJson());
        ApprovalContext addSignCtx = ApprovalContext.from(ut);
        List<UserSelectorVO> addSignCands = scopeResolver.listActionCandidates(task, addSignCtx, "add_sign", "10");
        assertEquals(List.of(40), addSignCands.stream().map(UserSelectorVO::getId).toList());
        when(userService.selectorInitByIds(List.of(40))).thenReturn(List.of(selector(40, "u40")));
        assertEquals(List.of(40), scopeResolver.validateAndResolveAddSignTargets(task, addSignCtx, List.of(40), "10")
                .stream().map(UserSelectorVO::getId).toList());
        assertThrows(BaseBusinessException.class,
                () -> scopeResolver.validateAndResolveAddSignTargets(task, addSignCtx, List.of(50), "10"));

        when(taskService.getVariableLocal("t-scope-1", ProcessConstants.VAR_TASK_ADD_SIGN_STATE))
                .thenReturn(new AddSignState("before", "10", List.of()).toJson());
        assertThrows(BaseBusinessException.class,
                () -> scopeResolver.listActionCandidates(task, addSignCtx, "add_sign", "10"));
    }

    @Test
    @DisplayName("多前置 prev_choose 聚合：last 终签人决定与 union 累选合并去重及办理态 NextUserTaskInfoVO 契约")
    void prevChooseMultiPolicyLastAndUnionFlow() {
        UserTask nextLast = userTaskWith("n_last", "prev_choose", "single", null);
        nextLast.setName("总监终审");
        addExt(nextLast, "candidatePool", CandidatePoolRule.ofUsers(10, 20).toJson());

        UserTask nextUnion = userTaskWith("n_union", "prev_choose", "countersign", null);
        nextUnion.setName("多部门会签");
        addExt(nextUnion, "candidatePool", CandidatePoolRule.ofUsers(10, 20, 30).toJson());
        addExt(nextUnion, "chooseMultiPolicy", "union");

        when(userService.getDisplayNamesByIds(any())).thenReturn(Map.of(10, "u10", 20, "u20", 30, "u30"));
        when(userService.selectorInitByIds(List.of(10, 20)))
                .thenReturn(List.of(selector(10, "u10"), selector(20, "u20")));
        when(userService.selectorInitByIds(List.of(10, 20, 30)))
                .thenReturn(List.of(selector(10, "u10"), selector(20, "u20"), selector(30, "u30")));

        // 1. FlowableFacade.toTaskNextUserTaskInfos：非终签人隐藏 last、展示 union 且可选填
        FlowableFacade facade = new FlowableFacade(null, null, candidateResolver, null, null, null);
        List<NextUserTaskInfoVO> nonLeaving = facade.toTaskNextUserTaskInfos(
                List.of(nextLast, nextUnion), "cur", false, Map.of());
        assertFalse(nonLeaving.get(0).isChooseSelectable());
        assertFalse(nonLeaving.get(0).isChooseRequired());
        assertNull(nonLeaving.get(0).getCandidateUsers());
        assertTrue(nonLeaving.get(1).isChooseSelectable());
        assertFalse(nonLeaving.get(1).isChooseRequired());
        assertEquals("union", nonLeaving.get(1).getChooseMultiPolicy());
        assertTrue(nonLeaving.get(1).getAccumulatedCandidateUserIds().isEmpty());

        // 已有前序提名 [10] 时，即使终签人也不强拦再次必填
        String unionKey = ProcessConstants.VAR_CHOOSE_UNION_PREFIX + "cur_n_union";
        List<NextUserTaskInfoVO> leavingWithAcc = facade.toTaskNextUserTaskInfos(
                List.of(nextLast, nextUnion), "cur", true, Map.of(unionKey, List.of(10)));
        assertTrue(leavingWithAcc.get(0).isChooseSelectable());
        assertTrue(leavingWithAcc.get(0).isChooseRequired());
        assertEquals("last", leavingWithAcc.get(0).getChooseMultiPolicy());
        assertTrue(leavingWithAcc.get(1).isChooseSelectable());
        assertFalse(leavingWithAcc.get(1).isChooseRequired());
        assertEquals(List.of(10), leavingWithAcc.get(1).getAccumulatedCandidateUserIds());

        // 2. CandidateResolver.resolveAndAccumulateChooseVariables：非终签人跳过 last 并累存 union
        Task task = mock(Task.class);
        when(task.getProcessInstanceId()).thenReturn("pi-u");
        when(task.getTaskDefinitionKey()).thenReturn("cur");
        when(task.getExecutionId()).thenReturn("exec-u");
        when(runtimeService.getVariable("pi-u", unionKey)).thenReturn(null);

        Map<String, Object> nonLeavingVars = candidateResolver.resolveAndAccumulateChooseVariables(
                task, List.of(nextLast, nextUnion), Map.of("n_union", List.of(10)), false, true);
        assertTrue(nonLeavingVars.isEmpty());
        verify(runtimeService).setVariable("pi-u", unionKey, List.of(10));

        // 终签人合并 union [10] + [20, 10] -> [10, 20]，同时校验 last，并清理暂存 unionKey
        when(runtimeService.getVariable("pi-u", unionKey)).thenReturn(List.of(10));
        Map<String, Object> leavingVars = candidateResolver.resolveAndAccumulateChooseVariables(
                task, List.of(nextLast, nextUnion), Map.of("n_last", List.of(20), "n_union", List.of(20, 10)), true, true);
        assertEquals(List.of(20), leavingVars.get(ProcessConstants.VAR_CHOOSE_PREFIX + "n_last"));
        assertEquals(List.of(10, 20), leavingVars.get(ProcessConstants.VAR_CHOOSE_PREFIX + "n_union"));
        verify(runtimeService).removeVariable("pi-u", unionKey);

        // 并行会签并发终签缺选 last 时给出友好刷新提示
        when(runtimeService.getVariable("exec-u", "nrOfCompletedInstances")).thenReturn(1);
        BaseBusinessException concurrentEx = assertThrows(BaseBusinessException.class,
                () -> candidateResolver.resolveAndAccumulateChooseVariables(
                        task, List.of(nextLast), Map.of(), true, true));
        assertTrue(concurrentEx.getMessage().contains("请刷新页面"));
    }

    @Test
    @DisplayName("FlowableFacade：toNextUserTaskInfos 完整输出正交契约字段并保序候选池")
    void flowableFacadeBuildsNextUserTaskInfoVoContract() {
        UserTask chooseSingle = userTaskWith("n1", "prev_choose", "single", null);
        chooseSingle.setName("经理单选");
        addExt(chooseSingle, "candidatePool", CandidatePoolRule.ofUsers(20, 10).toJson());

        UserTask chooseMulti = userTaskWith("n2", "prev_choose", "countersign", null);
        chooseMulti.setName("多部门会签");
        addExt(chooseMulti, "candidatePool", CandidatePoolRule.ofUsers(30, 10).toJson());

        UserTask specifiedSingle = userTaskWith("n3", "specified", "single", null);
        specifiedSingle.setName("固定单人");
        addExt(specifiedSingle, "candidatePool", CandidatePoolRule.ofUsers(10).toJson());

        when(userService.getDisplayNamesByIds(any())).thenReturn(Map.of(10, "u10", 20, "u20", 30, "u30"));
        when(userService.selectorInitByIds(List.of(20, 10)))
                .thenReturn(List.of(selector(10, "u10"), selector(20, "u20")));
        when(userService.selectorInitByIds(List.of(30, 10)))
                .thenReturn(List.of(selector(10, "u10"), selector(30, "u30")));

        FlowableFacade facade = new FlowableFacade(null, null, candidateResolver, null, null, null);
        List<NextUserTaskInfoVO> infos = facade.toNextUserTaskInfos(List.of(chooseSingle, chooseMulti, specifiedSingle));

        assertEquals(3, infos.size());

        NextUserTaskInfoVO info1 = infos.get(0);
        assertEquals("n1", info1.getNodeId());
        assertEquals("经理单选", info1.getNodeName());
        assertEquals("prev_choose", info1.getAssigneeStrategy());
        assertEquals("single", info1.getApprovalMode());
        assertTrue(info1.isChooseRequired());
        assertFalse(info1.isChooseMultiple());
        assertEquals(List.of(20, 10), info1.getCandidateUsers().stream().map(UserSelectorVO::getId).toList());

        NextUserTaskInfoVO info2 = infos.get(1);
        assertEquals("n2", info2.getNodeId());
        assertEquals("prev_choose", info2.getAssigneeStrategy());
        assertEquals("countersign", info2.getApprovalMode());
        assertTrue(info2.isChooseRequired());
        assertTrue(info2.isChooseMultiple());
        assertEquals(List.of(30, 10), info2.getCandidateUsers().stream().map(UserSelectorVO::getId).toList());

        NextUserTaskInfoVO info3 = infos.get(2);
        assertEquals("n3", info3.getNodeId());
        assertEquals("specified", info3.getAssigneeStrategy());
        assertEquals("single", info3.getApprovalMode());
        assertFalse(info3.isChooseRequired());
        assertFalse(info3.isChooseMultiple());
        assertNull(info3.getCandidateUsers());
    }

    private UserTask userTaskWith(String id, String strategy, String mode, String passRate) {
        UserTask ut = new UserTask();
        ut.setId(id);
        ut.setName(id);
        addExt(ut, "assigneeStrategy", strategy);
        addExt(ut, "approvalMode", mode);
        if (passRate != null) {
            addExt(ut, "passRate", passRate);
        }
        return ut;
    }

    private void addExt(UserTask ut, String name, String val) {
        ExtensionElement el = new ExtensionElement();
        el.setName(name);
        el.setElementText(val);
        ut.addExtensionElement(el);
    }

    private UserSelectorVO selector(int id, String name) {
        UserSelectorVO vo = new UserSelectorVO();
        vo.setId(id);
        vo.setUsername(name);
        vo.setNickname(name);
        return vo;
    }

}
