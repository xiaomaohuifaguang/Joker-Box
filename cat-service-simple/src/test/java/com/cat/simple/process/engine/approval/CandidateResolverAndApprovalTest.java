package com.cat.simple.process.engine.approval;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.enums.ApprovalTypeEnum;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.UserService;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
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
    @DisplayName("ApprovalUserTaskParseHandler：会签/或签/单实例/认领正确转译")
    void parseHandlerTranslatesApprovalTypes() {
        UserTask countersign = userTaskWith("t1", "1", "0.6");
        parseHandler.parse(null, countersign);
        assertNotNull(countersign.getLoopCharacteristics());
        assertTrue(countersign.getLoopCharacteristics().getCompletionCondition().contains("0.6"));
        assertEquals(1, countersign.getTaskListeners().size());

        UserTask claim = userTaskWith("t2", "4", null);
        parseHandler.parse(null, claim);
        assertEquals(List.of(ApprovalUserTaskParseHandler.CANDIDATE_USERS_EXPRESSION), claim.getCandidateUsers());

        UserTask choose = userTaskWith("t3", "7", null);
        parseHandler.parse(null, choose);
        assertEquals(ApprovalUserTaskParseHandler.SINGLE_ASSIGNEE_EXPRESSION, choose.getAssignee());
    }

    @Test
    @DisplayName("CandidateResolver：合并用户/角色/机构候选源并去重，且校验 CHOOSE 选人范围")
    void mergeCandidatesAndValidateChoose() {
        UserTask chooseTask = userTaskWith("u_choose", String.valueOf(ApprovalTypeEnum.CHOOSE.getCode()), null);
        addExt(chooseTask, "candidateUsers", "10");
        addExt(chooseTask, "candidateRoles", "2");
        addExt(chooseTask, "candidateDepts", "3");

        when(userService.selectorInitByIds(List.of(10))).thenReturn(List.of(selector(10, "u10")));
        when(userService.listUsersByRoleIds(List.of(2))).thenReturn(List.of(selector(10, "u10"), selector(20, "u20")));
        when(userService.listUsersByOrgIds(List.of(3))).thenReturn(List.of(selector(30, "u30")));

        Map<String, Object> vars = candidateResolver.resolveAndValidateChooseVariables(
                List.of(chooseTask), Map.of("u_choose", List.of(20)));
        assertEquals(List.of(20), vars.get(ProcessConstants.VAR_CHOOSE_PREFIX + "u_choose"));

        // 未选人报错且不 NPE
        assertThrows(BaseBusinessException.class,
                () -> candidateResolver.resolveAndValidateChooseVariables(List.of(chooseTask), null));
        // 单选节点选多人报错
        assertThrows(BaseBusinessException.class,
                () -> candidateResolver.resolveAndValidateChooseVariables(List.of(chooseTask), Map.of("u_choose", List.of(10, 20))));
        // 越界选人报错
        assertThrows(BaseBusinessException.class,
                () -> candidateResolver.resolveAndValidateChooseVariables(List.of(chooseTask), Map.of("u_choose", List.of(999))));
    }

    private UserTask userTaskWith(String id, String approvalType, String passRate) {
        UserTask ut = new UserTask();
        ut.setId(id);
        ut.setName(id);
        addExt(ut, "approvalType", approvalType);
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
