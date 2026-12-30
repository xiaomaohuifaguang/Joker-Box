package com.cat.simple.process.engine.approval;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.enums.ApprovalModeEnum;
import com.cat.simple.process.enums.AssigneeStrategyEnum;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.vo.NextUserTaskInfoVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.UserService;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.delegate.DelegateExecution;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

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
    private ProcessInstanceMapper processInstanceMapper;
    @Mock
    private UserService userService;

    private CandidateResolver candidateResolver;
    private final ApprovalUserTaskParseHandler parseHandler = new ApprovalUserTaskParseHandler();

    @BeforeEach
    void setUp() {
        candidateResolver = new CandidateResolver(
                repositoryServiceProvider, runtimeServiceProvider, processInstanceMapper, userService);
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

        // 非法正交组合解析为 null，parse 不挂载任务监听器
        UserTask illegal = userTaskWith("t6", "applicant_self", "countersign", null);
        assertNull(ApprovalContext.from(illegal));
        parseHandler.parse(null, illegal);
        assertTrue(illegal.getTaskListeners().isEmpty());
    }

    @Test
    @DisplayName("CandidateResolver：candidateUsers 严格按配置 ID 顺序保序展开，并合并角色/机构去重")
    void listCandidatesPreservesConfiguredUserOrderAndDeduplicates() {
        ApprovalContext ctx = new ApprovalContext(
                AssigneeStrategyEnum.SPECIFIED, ApprovalModeEnum.COUNTERSIGN, null,
                List.of("30", "10", "20"), List.of("2"), List.of(), List.of("3"),
                null, null, List.of(), null, null, null);

        // 模拟 SQL IN 查询乱序返回
        when(userService.selectorInitByIds(List.of(30, 10, 20)))
                .thenReturn(List.of(selector(10, "u10"), selector(20, "u20"), selector(30, "u30")));
        when(userService.listUsersByRoleIds(List.of(2)))
                .thenReturn(List.of(selector(10, "u10"), selector(40, "u40")));
        when(userService.listUsersByOrgIds(List.of(3)))
                .thenReturn(List.of(selector(50, "u50")));

        List<UserSelectorVO> result = candidateResolver.listCandidateUsersWithoutApplicant(ctx);
        assertEquals(List.of(30, 10, 20, 40, 50),
                result.stream().map(UserSelectorVO::getId).toList());
    }

    @Test
    @DisplayName("CandidateResolver：校验 PREV_CHOOSE 单选/多选与候选池越权")
    void validateChooseSingleAndMultiple() {
        UserTask chooseSingle = userTaskWith("u_choose_single", "prev_choose", "single", null);
        addExt(chooseSingle, "candidateUsers", "10");
        addExt(chooseSingle, "candidateRoles", "2");
        addExt(chooseSingle, "candidateDepts", "3");

        UserTask chooseMulti = userTaskWith("u_choose_multi", "prev_choose", "countersign", null);
        addExt(chooseMulti, "candidateUsers", "10,20");

        when(userService.selectorInitByIds(List.of(10))).thenReturn(List.of(selector(10, "u10")));
        when(userService.listUsersByRoleIds(List.of(2))).thenReturn(List.of(selector(10, "u10"), selector(20, "u20")));
        when(userService.listUsersByOrgIds(List.of(3))).thenReturn(List.of(selector(30, "u30")));
        when(userService.selectorInitByIds(List.of(10, 20))).thenReturn(List.of(selector(10, "u10"), selector(20, "u20")));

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
        addExt(specifiedSingle, "candidateUsers", "10");

        UserTask chooseSingle = userTaskWith("u_choose_single", "prev_choose", "single", null);
        addExt(chooseSingle, "candidateUsers", "10,20");

        UserTask chooseMulti = userTaskWith("u_choose_multi", "prev_choose", "countersign", null);
        addExt(chooseMulti, "candidateUsers", "10,20,30");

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

        when(userService.selectorInitByIds(List.of(10))).thenReturn(List.of(selector(10, "u10")));
        when(userService.selectorInitByIds(List.of(10, 20)))
                .thenReturn(List.of(selector(10, "u10"), selector(20, "u20")));
        when(userService.selectorInitByIds(List.of(10, 20, 30)))
                .thenReturn(List.of(selector(10, "u10"), selector(20, "u20"), selector(30, "u30")));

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
                new java.util.ArrayList<>(List.of("30", "10")));
    }

    @Test
    @DisplayName("FlowableFacade：toNextUserTaskInfos 完整输出正交契约字段并保序候选池")
    void flowableFacadeBuildsNextUserTaskInfoVoContract() {
        UserTask chooseSingle = userTaskWith("n1", "prev_choose", "single", null);
        chooseSingle.setName("经理单选");
        addExt(chooseSingle, "candidateUsers", "20,10");

        UserTask chooseMulti = userTaskWith("n2", "prev_choose", "countersign", null);
        chooseMulti.setName("多部门会签");
        addExt(chooseMulti, "candidateUsers", "30,10");

        UserTask specifiedSingle = userTaskWith("n3", "specified", "single", null);
        specifiedSingle.setName("固定单人");
        addExt(specifiedSingle, "candidateUsers", "10");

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
