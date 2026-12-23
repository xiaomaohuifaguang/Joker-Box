package com.cat.simple.process.engine.bpmn;

import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.service.DynamicFormService;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.delegate.DemoServiceTask;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.gateway.ConditionOperatorRegistry;
import com.cat.simple.process.engine.gateway.GatewayConditionValidator;
import com.cat.simple.process.model.designer.DesignerEdge;
import com.cat.simple.process.model.designer.DesignerNode;
import com.cat.simple.process.model.designer.RawData;
import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import com.cat.simple.process.model.vo.ProcessValidationIssueVO;
import com.cat.simple.process.model.vo.ProcessValidationResultVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationContext;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProcessDefinitionValidator 全量强校验单元测试")
class ProcessDefinitionValidatorTest {

    @Mock
    private CandidateResolver candidateResolver;
    @Mock
    private DynamicFormService dynamicFormService;
    @Mock
    private ApplicationContext applicationContext;

    private ProcessDefinitionValidator validator;

    @BeforeEach
    void setUp() {
        BpmnModelBuilder builder = new BpmnModelBuilder();
        BpmnValidator bpmnValidator = new BpmnValidator();
        GatewayConditionValidator gatewayValidator =
                new GatewayConditionValidator(new ConditionOperatorRegistry(), dynamicFormService);
        validator = new ProcessDefinitionValidator(
                builder, bpmnValidator, gatewayValidator, candidateResolver, dynamicFormService, applicationContext);
    }

    @Test
    @DisplayName("完整合规画布（含分叉/汇聚网关、表单权限、ServiceTask 与 UserTask）校验通过且零警告")
    void validFullProcessPassesWithoutIssues() {
        RawData rawData = new RawData();
        rawData.setNodes(List.of(
                node("start", "startEvent", Map.of(
                        "label", "开始",
                        "inheritMainForm", true,
                        "fieldPermissions", List.of(Map.of("fieldKey", "amount", "permission", "REQUIRED"))
                )),
                node("applyNode", "userTask", Map.of(
                        "label", "申请人",
                        "approvalType", "0",
                        "actionButtons", "pass"
                )),
                node("gwSplit", "exclusiveGateway", Map.of("label", "金额分叉")),
                node("u1", "userTask", Map.of(
                        "label", "经理审批",
                        "approvalType", "1",
                        "candidateUsers", "2,3",
                        "passRate", "0.50",
                        "autoApproveIfSelf", "1",
                        "actionButtons", "pass,back,reject",
                        "backType", "specific",
                        "backNodeId", "applyNode",
                        "backAssigneePolicy", "auto"
                )),
                node("s1", "serviceTask", Map.of(
                        "label", "同步财务",
                        "delegateExpression", "delegateDemoService",
                        "async", true
                )),
                node("gwJoin", "exclusiveGateway", Map.of("label", "汇聚")),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        // 汇聚网关单出线即使残留旧草稿空 ruleTree 也应豁免放行
        rawData.setEdges(List.of(
                edge("e0", "start", "applyNode", null),
                edge("e1", "applyNode", "gwSplit", null),
                edge("e2", "gwSplit", "u1", Map.of(
                        "label", "大额",
                        "isDefault", false,
                        "conditionType", "CUSTOM",
                        "ruleTree", List.of(Map.of(
                                "nodeType", "CONDITION",
                                "category", "FORM_FIELD",
                                "fieldKey", "amount",
                                "operator", "GT",
                                "value", 1000
                        ))
                )),
                edge("e3", "gwSplit", "s1", Map.of("label", "默认", "isDefault", true)),
                edge("e4", "u1", "gwJoin", null),
                edge("e5", "s1", "gwJoin", null),
                edge("e6", "gwJoin", "end", Map.of(
                        "isDefault", false,
                        "conditionType", "CUSTOM",
                        "ruleTree", List.of(Map.of("nodeType", "AND", "children", List.of()))
                ))
        ));

        when(dynamicFormService.listFieldsByVersion("form-1", "1"))
                .thenReturn(List.of(new DynamicFormFieldVO().setFieldId("amount")));
        when(candidateResolver.listCandidateUsersWithoutApplicant(any()))
                .thenReturn(List.of(new UserSelectorVO().setId(2), new UserSelectorVO().setId(3)));
        when(applicationContext.containsBean("delegateDemoService")).thenReturn(true);
        when(applicationContext.getBean("delegateDemoService")).thenReturn(new DemoServiceTask());

        ProcessDefinitionFormDO globalForm = new ProcessDefinitionFormDO()
                .setFormId("form-1").setFormVersion("1").setBindType(ProcessConstants.BIND_TYPE_GLOBAL);

        ProcessDefinitionValidator.ValidationOutcome outcome = validator.validate(
                "process_demo", "报销流程", "oa", "desc", rawData, globalForm);

        assertTrue(outcome.result().isValid(), () -> "预期无错，实际错误: " + outcome.result().getErrors());
        assertTrue(outcome.result().getWarnings().isEmpty());
        assertNotNull(outcome.buildResult());
        assertEquals(2, outcome.buildResult().gatewayConditions().size());
    }

    @Test
    @DisplayName("全量收集：一次性暴露基础、拓扑、UserTask、ServiceTask、字段权限与网关条件全部错误")
    void collectAllErrorsAcrossAllCategories() {
        RawData rawData = new RawData();
        rawData.setNodes(List.of(
                node("start1", "startEvent", Map.of("label", "开始1", "inheritMainForm", true)),
                node("start2", "startEvent", Map.of("label", "开始2")),
                node("badType", "unknownNote", Map.of("label", "非法类型")),
                node("uBad", "userTask", Map.of(
                        "label", "问题审批",
                        "approvalType", "5",
                        "candidateUsers", "",
                        "passRate", "0",
                        "randomCount", 0,
                        "autoApproveIfSelf", "yes",
                        "actionButtons", "back,invalidBtn",
                        "backType", "specific",
                        "backNodeId", "sBad",
                        "backAssigneePolicy", "unknown_policy"
                )),
                node("sBad", "serviceTask", Map.of(
                        "label", "非法服务",
                        "delegateExpression", "evilBean",
                        "async", "notBool"
                )),
                node("uDead", "userTask", Map.of(
                        "label", "死循环节点",
                        "approvalType", "0",
                        "actionButtons", "pass"
                )),
                node("gw1", "exclusiveGateway", Map.of("label", "异常网关")),
                node("end1", "endEvent", Map.of("label", "结束"))
        ));
        rawData.setEdges(List.of(
                edge("eStart", "start1", "gw1", null),
                edge("eBackToStart", "end1", "start1", null),
                edge("eSelf", "uBad", "uBad", null),
                edge("eGw1", "gw1", "uBad", Map.of(
                        "label", "原生错语法",
                        "isDefault", false,
                        "conditionType", "NATIVE",
                        "nativeExpression", "${amount >"
                )),
                edge("eGw2", "gw1", "sBad", Map.of(
                        "label", "无表单用表单字段",
                        "isDefault", false,
                        "conditionType", "CUSTOM",
                        "ruleTree", List.of(Map.of(
                                "nodeType", "CONDITION",
                                "category", "FORM_FIELD",
                                "fieldKey", "amount",
                                "operator", "REGEX",
                                "value", "[unclosed"
                        ))
                )),
                edge("eToEnd", "sBad", "end1", null),
                edge("eDead1", "uBad", "uDead", null),
                edge("eDead2", "uDead", "uDead", null)
        ));

        ProcessValidationResultVO res = validator.validate(
                null, "", "bad_cat", null, rawData, null).result();

        assertFalse(res.isValid());
        List<ProcessValidationIssueVO> errors = res.getErrors();

        assertTrue(hasIssue(errors, "GLOBAL", null, "processName"));
        assertTrue(hasIssue(errors, "GLOBAL", null, "processCategory"));
        assertTrue(hasIssue(errors, "GLOBAL", null, "topology"));
        assertTrue(hasIssue(errors, "NODE", "badType", "topology"));
        assertTrue(hasIssue(errors, "NODE", "start1", "inheritMainForm"));
        assertTrue(hasIssue(errors, "NODE", "uBad", "candidateUsers"));
        assertTrue(hasIssue(errors, "NODE", "uBad", "passRate"));
        assertTrue(hasIssue(errors, "NODE", "uBad", "randomCount"));
        assertTrue(hasIssue(errors, "NODE", "uBad", "autoApproveIfSelf"));
        assertTrue(hasIssue(errors, "NODE", "uBad", "actionButtons"));
        assertTrue(hasIssue(errors, "NODE", "uBad", "backNodeId"));
        assertTrue(hasIssue(errors, "NODE", "uBad", "backAssigneePolicy"));
        assertTrue(hasIssue(errors, "NODE", "sBad", "delegateExpression"));
        assertTrue(hasIssue(errors, "NODE", "sBad", "async"));
        assertTrue(hasIssue(errors, "EDGE", "eSelf", "topology"));
        assertTrue(hasIssue(errors, "EDGE", "eGw1", "nativeExpression"));
        assertTrue(hasIssue(errors, "EDGE", "eGw2", "ruleTree"));
        assertTrue(hasIssue(res.getWarnings(), "NODE", "gw1", "defaultFlow"));
    }

    @Test
    @DisplayName("表单权限强校验：拦截非法权限值、重复 fieldKey、表单不存在字段与 DRAFT 表单")
    void validateFormBindingAndFieldPermissions() {
        RawData rawData = new RawData();
        rawData.setNodes(List.of(
                node("start", "startEvent", Map.of(
                        "label", "开始",
                        "inheritMainForm", true,
                        "fieldPermissions", List.of(
                                Map.of("fieldKey", "amount", "permission", "EDITABLE"),
                                Map.of("fieldKey", "amount", "permission", "READONLY"),
                                Map.of("fieldKey", "ghost_field", "permission", "HIDDEN")
                        )
                )),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        rawData.setEdges(List.of(edge("e1", "start", "end", null)));

        when(dynamicFormService.listFieldsByVersion("form-1", "1"))
                .thenReturn(List.of(new DynamicFormFieldVO().setFieldId("amount")));

        ProcessDefinitionFormDO globalForm = new ProcessDefinitionFormDO()
                .setFormId("form-1").setFormVersion("1");
        ProcessValidationResultVO res = validator.validate(
                "p1", "测试", "oa", null, rawData, globalForm).result();

        assertFalse(res.isValid());
        long permErrors = res.getErrors().stream()
                .filter(i -> "start".equals(i.getTargetId()) && "fieldPermissions".equals(i.getField()))
                .count();
        assertEquals(3, permErrors);

        // 绑定 DRAFT 版本直接拦截
        ProcessDefinitionFormDO draftForm = new ProcessDefinitionFormDO()
                .setFormId("form-1").setFormVersion(ProcessConstants.VERSION_DRAFT);
        ProcessValidationResultVO draftRes = validator.validate(
                "p1", "测试", "oa", null, rawData, draftForm).result();
        assertTrue(hasIssue(draftRes.getErrors(), "GLOBAL", null, "globalFormBinding"));
    }

    @Test
    @DisplayName("风险警告不阻断发布：节点缺名称、randomCount 大于候选池、分叉网关缺默认分支均为 warning 且 valid=true")
    void warningsDoNotBlockPublish() {
        RawData rawData = new RawData();
        rawData.setNodes(List.of(
                node("start", "startEvent", Map.of("label", "开始")),
                node("gw", "inclusiveGateway", Map.of("label", "包容分叉")),
                node("u1", "userTask", Map.of(
                        "approvalType", "6",
                        "candidateUsers", "10,11",
                        "randomCount", 5,
                        "actionButtons", "pass"
                )),
                node("u2", "userTask", Map.of(
                        "label", "分支2",
                        "approvalType", "0",
                        "actionButtons", "pass"
                )),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        rawData.setEdges(List.of(
                edge("e0", "start", "gw", null),
                edge("e1", "gw", "u1", Map.of(
                        "isDefault", false,
                        "conditionType", "NATIVE",
                        "nativeExpression", "${flag == 1}"
                )),
                edge("e2", "gw", "u2", Map.of(
                        "isDefault", false,
                        "conditionType", "CUSTOM",
                        "ruleTree", List.of(Map.of(
                                "nodeType", "CONDITION",
                                "category", "PROCESS_VARIABLE",
                                "fieldKey", "code",
                                "operator", "REGEX",
                                "value", "^OK-\\d+$"
                        ))
                )),
                edge("e3", "u1", "end", null),
                edge("e4", "u2", "end", null)
        ));

        when(candidateResolver.listCandidateUsersWithoutApplicant(any()))
                .thenReturn(List.of(new UserSelectorVO().setId(10), new UserSelectorVO().setId(11)));

        ProcessValidationResultVO res = validator.validate("p_warn", "警告流程", "default", null, rawData, null).result();
        assertTrue(res.isValid(), () -> "预期无 error，实际: " + res.getErrors());
        assertTrue(hasIssue(res.getWarnings(), "NODE", "u1", "label"));
        assertTrue(hasIssue(res.getWarnings(), "NODE", "u1", "randomCount"));
        assertTrue(hasIssue(res.getWarnings(), "NODE", "gw", "defaultFlow"));
    }

    @Test
    @DisplayName("固定驳回目标不在当前节点上游、候选池展开为空、非法 REGEX 均被拦截")
    void rejectDownstreamBackTargetAndEmptyPoolAndBadRegex() {
        RawData rawData = new RawData();
        rawData.setNodes(List.of(
                node("start", "startEvent", Map.of("label", "开始")),
                node("u1", "userTask", Map.of(
                        "label", "前置节点",
                        "approvalType", "2",
                        "candidateRoles", "99",
                        "actionButtons", "pass,back",
                        "backType", "specific",
                        "backNodeId", "u2"
                )),
                node("u2", "userTask", Map.of(
                        "label", "后置节点",
                        "approvalType", "0",
                        "actionButtons", "pass"
                )),
                node("gw", "exclusiveGateway", Map.of("label", "判断")),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        rawData.setEdges(List.of(
                edge("e1", "start", "u1", null),
                edge("e2", "u1", "u2", null),
                edge("e3", "u2", "gw", null),
                edge("e4", "gw", "end", Map.of(
                        "isDefault", false,
                        "conditionType", "CUSTOM",
                        "ruleTree", List.of(Map.of(
                                "nodeType", "CONDITION",
                                "category", "PROCESS_VARIABLE",
                                "fieldKey", "tag",
                                "operator", "REGEX",
                                "value", "[bad("
                        ))
                )),
                edge("e5", "gw", "end", Map.of("isDefault", true))
        ));
        when(candidateResolver.listCandidateUsersWithoutApplicant(any())).thenReturn(List.of());

        ProcessValidationResultVO res = validator.validate("p3", "测试", "oa", null, rawData, null).result();
        assertFalse(res.isValid());
        assertTrue(hasIssue(res.getErrors(), "NODE", "u1", "candidateUsers"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "u1", "backNodeId"));
        assertTrue(hasIssue(res.getErrors(), "EDGE", "e4", "ruleTree"));
    }

    private boolean hasIssue(List<ProcessValidationIssueVO> issues, String scope, String targetId, String field) {
        return issues.stream().anyMatch(i ->
                scope.equals(i.getScope())
                        && (targetId == null ? i.getTargetId() == null : targetId.equals(i.getTargetId()))
                        && field.equals(i.getField()));
    }

    private DesignerNode node(String id, String type, Map<String, Object> data) {
        DesignerNode n = new DesignerNode();
        n.setId(id);
        n.setType(type);
        n.setData(new HashMap<>(data));
        return n;
    }

    private DesignerEdge edge(String id, String source, String target, Map<String, Object> data) {
        DesignerEdge e = new DesignerEdge();
        e.setId(id);
        e.setSource(source);
        e.setTarget(target);
        e.setData(data == null ? null : new HashMap<>(data));
        return e;
    }

}
