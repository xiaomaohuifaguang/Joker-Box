package com.cat.simple.process.engine.bpmn;

import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.service.DynamicFormService;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.delegate.DemoServiceTask;
import com.cat.simple.process.engine.approval.CandidatePoolRule;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.gateway.ConditionOperatorRegistry;
import com.cat.simple.process.engine.gateway.GatewayConditionValidator;
import com.cat.simple.process.model.designer.DesignerEdge;
import com.cat.simple.process.model.designer.DesignerNode;
import com.cat.simple.process.model.designer.RawData;
import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import com.cat.simple.process.model.vo.ProcessValidationIssueVO;
import com.cat.simple.process.model.vo.ProcessValidationResultVO;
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
                        "assigneeStrategy", "applicant_self",
                        "approvalMode", "single",
                        "actionButtons", "pass"
                )),
                node("gwSplit", "exclusiveGateway", Map.of("label", "金额分叉")),
                node("u1", "userTask", Map.of(
                        "label", "经理审批",
                        "assigneeStrategy", "specified",
                        "approvalMode", "countersign",
                        "candidatePool", userPool(2, 3),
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
        when(candidateResolver.evaluatePool(any()))
                .thenReturn(poolEval(List.of(2, 3)));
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
                node("uBad", "userTask", Map.ofEntries(
                        Map.entry("label", "问题审批"),
                        Map.entry("assigneeStrategy", "random"),
                        Map.entry("approvalMode", "countersign"),
                        Map.entry("passRate", "0"),
                        Map.entry("randomCount", 0),
                        Map.entry("autoApproveIfSelf", "yes"),
                        Map.entry("actionButtons", "back,invalidBtn"),
                        Map.entry("backType", "specific"),
                        Map.entry("backNodeId", "sBad"),
                        Map.entry("backAssigneePolicy", "unknown_policy")
                )),
                node("sBad", "serviceTask", Map.of(
                        "label", "非法服务",
                        "delegateExpression", "evilBean",
                        "async", "notBool"
                )),
                node("uDead", "userTask", Map.of(
                        "label", "死循环节点",
                        "assigneeStrategy", "applicant_self",
                        "approvalMode", "single",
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
        assertTrue(hasIssue(errors, "NODE", "uBad", "candidatePool"));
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
                        "assigneeStrategy", "random",
                        "approvalMode", "or_sign",
                        "candidatePool", userPool(10, 11),
                        "randomCount", 5,
                        "actionButtons", "pass"
                )),
                node("u2", "userTask", Map.of(
                        "label", "分支2",
                        "assigneeStrategy", "applicant_self",
                        "approvalMode", "single",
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

        when(candidateResolver.evaluatePool(any()))
                .thenReturn(poolEval(List.of(10, 11)));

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
                        "assigneeStrategy", "specified",
                        "approvalMode", "or_sign",
                        "candidatePool", rulePool("role", List.of(99)),
                        "actionButtons", "pass,back",
                        "backType", "specific",
                        "backNodeId", "u2"
                )),
                node("u2", "userTask", Map.of(
                        "label", "后置节点",
                        "assigneeStrategy", "applicant_self",
                        "approvalMode", "single",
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
        when(candidateResolver.evaluatePool(any())).thenReturn(CandidateResolver.PoolEvaluation.EMPTY);

        ProcessValidationResultVO res = validator.validate("p3", "测试", "oa", null, rawData, null).result();
        assertFalse(res.isValid());
        assertTrue(hasIssue(res.getErrors(), "NODE", "u1", "candidatePool"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "u1", "backNodeId"));
        assertTrue(hasIssue(res.getErrors(), "EDGE", "e4", "ruleTree"));
    }

    @Test
    @DisplayName("退回模式增强强校验：applyNode 禁配自审、不可逆目标拦截、白名单与枚举校验全覆盖")
    void validatesEnhancedBackRulesAndApplyNodeConstraint() {
        RawData rawData = new RawData();
        rawData.setNodes(List.of(
                node("start", "startEvent", Map.of("label", "开始")),
                node("applyNode", "userTask", Map.of(
                        "label", "申请人",
                        "assigneeStrategy", "applicant_self",
                        "approvalMode", "single",
                        "autoApproveIfSelf", "1",
                        "actionButtons", "pass"
                )),
                node("pay", "userTask", Map.of(
                        "label", "财务打款",
                        "assigneeStrategy", "random",
                        "approvalMode", "single",
                        "candidatePool", userPool(2),
                        "backTargetAllowed", false,
                        "actionButtons", "pass"
                )),
                node("uBadSpecific", "userTask", Map.ofEntries(
                        Map.entry("label", "归档审核"),
                        Map.entry("assigneeStrategy", "specified"),
                        Map.entry("approvalMode", "countersign"),
                        Map.entry("candidatePool", userPool(3)),
                        Map.entry("actionButtons", "pass,back"),
                        Map.entry("backType", "specific"),
                        Map.entry("backNodeId", "applyNode"),
                        Map.entry("backReturnStrategy", "bad_strategy"),
                        Map.entry("backParallelPolicy", "bad_parallel"),
                        Map.entry("backMultiInstancePolicy", "bad_mi")
                )),
                node("uBadChoose", "userTask", Map.of(
                        "label", "终审",
                        "assigneeStrategy", "random",
                        "approvalMode", "single",
                        "candidatePool", userPool(4),
                        "actionButtons", "pass,back",
                        "backType", "choose",
                        "backCandidateNodeIds", "pay,missingNode",
                        "backMultiInstancePolicy", "bad_mi"
                )),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        rawData.setEdges(List.of(
                edge("e0", "start", "applyNode", null),
                edge("e1", "applyNode", "pay", null),
                edge("e2", "pay", "uBadSpecific", null),
                edge("e3", "uBadSpecific", "uBadChoose", null),
                edge("e4", "uBadChoose", "end", null)
        ));
        when(candidateResolver.evaluatePool(any()))
                .thenReturn(poolEval(List.of(2)));

        ProcessValidationResultVO res = validator.validate("p_back_enh", "退回增强校验", "oa", null, rawData, null).result();
        assertFalse(res.isValid());
        assertTrue(hasIssue(res.getErrors(), "NODE", "applyNode", "autoApproveIfSelf"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "uBadSpecific", "backNodeId"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "uBadSpecific", "backReturnStrategy"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "uBadSpecific", "backParallelPolicy"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "uBadSpecific", "backMultiInstancePolicy"));
        assertFalse(hasIssue(res.getErrors(), "NODE", "uBadChoose", "backMultiInstancePolicy"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "uBadChoose", "backCandidateNodeIds"));
    }

    @Test
    @DisplayName("退回模式增强合规画布（specific->applyNode / direct_return / skip_approved / current_branch_only）校验通过")
    void validEnhancedBackConfigPasses() {
        RawData rawData = new RawData();
        rawData.setNodes(List.of(
                node("start", "startEvent", Map.of("label", "开始")),
                node("applyNode", "userTask", Map.of(
                        "label", "申请人",
                        "assigneeStrategy", "applicant_self",
                        "approvalMode", "single",
                        "actionButtons", "pass"
                )),
                node("cs", "userTask", Map.ofEntries(
                        Map.entry("label", "部门会签"),
                        Map.entry("assigneeStrategy", "specified"),
                        Map.entry("approvalMode", "countersign"),
                        Map.entry("candidatePool", userPool(2, 3)),
                        Map.entry("passRate", "0.50"),
                        Map.entry("backMultiInstancePolicy", "skip_approved"),
                        Map.entry("backTargetAllowed", true),
                        Map.entry("actionButtons", "pass,back"),
                        Map.entry("backType", "specific"),
                        Map.entry("backNodeId", "applyNode"),
                        Map.entry("backReturnStrategy", "direct_return"),
                        Map.entry("backGatewayGuard", true),
                        Map.entry("backParallelPolicy", "current_branch_only")
                )),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        rawData.setEdges(List.of(
                edge("e0", "start", "applyNode", null),
                edge("e1", "applyNode", "cs", null),
                edge("e2", "cs", "end", null)
        ));
        when(candidateResolver.evaluatePool(any()))
                .thenReturn(poolEval(List.of(2, 3)));

        ProcessValidationResultVO res = validator.validate("p_back_ok", "合规退回", "oa", null, rawData, null).result();
        assertTrue(res.isValid(), () -> "意外校验失败: " + res.getErrors());
        assertTrue(res.getWarnings().isEmpty());
    }

    @Test
    @DisplayName("复杂拓扑强校验：首节点禁开驳回、并行同分支无前置、跨分叉矛盾 A、汇合后退进并行块防死锁与带环禁选下游")
    void validatesComplexTopologyBackConstraints() {
        // 1. 并行分支 + 汇合 + 首节点误开驳回
        RawData parallelData = new RawData();
        parallelData.setNodes(List.of(
                node("start", "startEvent", Map.of("label", "开始")),
                node("applyNode", "userTask", Map.of(
                        "label", "申请人",
                        "assigneeStrategy", "applicant_self",
                        "approvalMode", "single",
                        "actionButtons", "pass,back",
                        "backType", "prev"
                )),
                node("pgFork", "parallelGateway", Map.of("label", "并行分叉")),
                node("b1", "userTask", Map.of(
                        "label", "分支B1",
                        "assigneeStrategy", "random",
                        "approvalMode", "single",
                        "candidatePool", userPool(2),
                        "actionButtons", "pass,back",
                        "backType", "prev",
                        "backParallelPolicy", "current_branch_only"
                )),
                node("b2", "userTask", Map.of(
                        "label", "分支B2",
                        "assigneeStrategy", "random",
                        "approvalMode", "single",
                        "candidatePool", userPool(2),
                        "actionButtons", "pass,back",
                        "backType", "specific",
                        "backNodeId", "applyNode",
                        "backParallelPolicy", "current_branch_only"
                )),
                node("c1", "userTask", Map.of(
                        "label", "分支C1",
                        "assigneeStrategy", "random",
                        "approvalMode", "single",
                        "candidatePool", userPool(3),
                        "actionButtons", "pass"
                )),
                node("pgJoin", "parallelGateway", Map.of("label", "并行汇合")),
                node("afterJoin", "userTask", Map.of(
                        "label", "汇合后终审",
                        "assigneeStrategy", "random",
                        "approvalMode", "single",
                        "candidatePool", userPool(4),
                        "actionButtons", "pass,back",
                        "backType", "specific",
                        "backNodeId", "b2"
                )),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        parallelData.setEdges(List.of(
                edge("e0", "start", "applyNode", null),
                edge("e1", "applyNode", "pgFork", null),
                edge("e2", "pgFork", "b1", null),
                edge("e3", "b1", "b2", null),
                edge("e4", "b2", "pgJoin", null),
                edge("e5", "pgFork", "c1", null),
                edge("e6", "c1", "pgJoin", null),
                edge("e7", "pgJoin", "afterJoin", null),
                edge("e8", "afterJoin", "end", null)
        ));
        when(candidateResolver.evaluatePool(any()))
                .thenReturn(poolEval(List.of(2)));

        ProcessValidationResultVO parRes = validator.validate("p_par_chk", "并行强校验", "oa", null, parallelData, null).result();
        assertFalse(parRes.isValid());
        // 矛盾 B：首节点 applyNode 无上游前置，报 actionButtons
        assertTrue(hasIssue(parRes.getErrors(), "NODE", "applyNode", "actionButtons"));
        // 矛盾 B 细化：b1 仅因 current_branch_only 导致同分支无前置，报 backParallelPolicy
        assertTrue(hasIssue(parRes.getErrors(), "NODE", "b1", "backParallelPolicy"));
        // 矛盾 A：b2 在 current_branch_only 下跨并行分叉网关指定 applyNode，报 backNodeId
        assertTrue(hasIssue(parRes.getErrors(), "NODE", "b2", "backNodeId"));
        // 防死锁：afterJoin 跨并行汇合指定分支内节点 b2，报 backNodeId
        assertTrue(hasIssue(parRes.getErrors(), "NODE", "afterJoin", "backNodeId"));

        // 2. 带环图：Start -> A -> B -> C -> GW -> A，B 指定下游 C 为退回目标应报错
        RawData cycleData = new RawData();
        cycleData.setNodes(List.of(
                node("start", "startEvent", Map.of("label", "开始")),
                node("nodeA", "userTask", Map.of("label", "节点A", "assigneeStrategy", "applicant_self", "approvalMode", "single", "actionButtons", "pass")),
                node("nodeB", "userTask", Map.of(
                        "label", "节点B", "assigneeStrategy", "random", "approvalMode", "single", "candidatePool", userPool(2),
                        "actionButtons", "pass,back", "backType", "specific", "backNodeId", "nodeC"
                )),
                node("nodeC", "userTask", Map.of("label", "节点C", "assigneeStrategy", "random", "approvalMode", "single", "candidatePool", userPool(3), "actionButtons", "pass")),
                node("gwLoop", "exclusiveGateway", Map.of("label", "循环判断")),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        cycleData.setEdges(List.of(
                edge("c0", "start", "nodeA", null),
                edge("c1", "nodeA", "nodeB", null),
                edge("c2", "nodeB", "nodeC", null),
                edge("c3", "nodeC", "gwLoop", null),
                edge("c4", "gwLoop", "nodeA", Map.of("isDefault", false, "conditionType", "NATIVE", "nativeExpression", "${retry == true}")),
                edge("c5", "gwLoop", "end", Map.of("isDefault", true))
        ));
        ProcessValidationResultVO cycRes = validator.validate("p_cyc_chk", "带环强校验", "oa", null, cycleData, null).result();
        assertFalse(cycRes.isValid());
        assertTrue(hasIssue(cycRes.getErrors(), "NODE", "nodeB", "backNodeId"));
    }

    @Test
    @DisplayName("正交审批模型强校验：拦截缺字段、非法组合、specified+single 多人与禁用 group 类型")
    void validatesOrthogonalApprovalMatrixAndCandidateGroups() {
        RawData rawData = new RawData();
        rawData.setNodes(List.of(
                node("start", "startEvent", Map.of("label", "开始")),
                node("missingBoth", "userTask", Map.of("label", "未配策略模式", "actionButtons", "pass")),
                node("illegalSelf", "userTask", Map.of(
                        "label", "申请人会签非法", "assigneeStrategy", "applicant_self",
                        "approvalMode", "countersign", "actionButtons", "pass")),
                node("illegalRandomClaim", "userTask", Map.of(
                        "label", "随机认领非法", "assigneeStrategy", "random",
                        "approvalMode", "claim", "candidatePool", userPool(2), "actionButtons", "pass")),
                node("illegalChooseClaim", "userTask", Map.of(
                        "label", "自选认领非法", "assigneeStrategy", "prev_choose",
                        "approvalMode", "claim", "candidatePool", userPool(2), "actionButtons", "pass")),
                node("singleMultiUsers", "userTask", Map.of(
                        "label", "指定单人多候选", "assigneeStrategy", "specified",
                        "approvalMode", "single", "candidatePool", userPool(2, 3), "actionButtons", "pass")),
                node("singleOneUser", "userTask", Map.of(
                        "label", "指定单人单候选", "assigneeStrategy", "specified",
                        "approvalMode", "single", "candidatePool", userPool(2), "actionButtons", "pass")),
                node("withGroup", "userTask", Map.of(
                        "label", "用户组未启用", "assigneeStrategy", "specified",
                        "approvalMode", "countersign", "candidatePool", rulePool("group", List.of(7)), "actionButtons", "pass")),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        rawData.setEdges(List.of(
                edge("e0", "start", "missingBoth", null),
                edge("e1", "missingBoth", "illegalSelf", null),
                edge("e2", "illegalSelf", "illegalRandomClaim", null),
                edge("e3", "illegalRandomClaim", "illegalChooseClaim", null),
                edge("e4", "illegalChooseClaim", "singleMultiUsers", null),
                edge("e5", "singleMultiUsers", "singleOneUser", null),
                edge("e6", "singleOneUser", "withGroup", null),
                edge("e7", "withGroup", "end", null)
        ));
        when(candidateResolver.evaluatePool(any()))
                .thenAnswer(inv -> {
                    CandidatePoolRule rule = inv.getArgument(0);
                    List<Integer> ids = rule.groups().get(0).rules().get(0).ids();
                    return poolEval(ids);
                });

        ProcessValidationResultVO res = validator.validate("p_matrix", "正交矩阵", "oa", null, rawData, null).result();
        assertFalse(res.isValid());
        assertTrue(hasIssue(res.getErrors(), "NODE", "missingBoth", "assigneeStrategy"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "missingBoth", "approvalMode"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "illegalSelf", "approvalMode"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "illegalRandomClaim", "approvalMode"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "illegalChooseClaim", "approvalMode"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "singleMultiUsers", "candidatePool"));
        assertFalse(res.getErrors().stream().anyMatch(i -> "singleOneUser".equals(i.getTargetId())));
        assertTrue(hasIssue(res.getErrors(), "NODE", "withGroup", "candidatePool"));
    }

    @Test
    @DisplayName("二阶段A强校验：顺序会签角色/部门警告、applyNode 禁配转办委派、转办/委派 4 档范围与策略组校验")
    void validatesSequentialCountersignAndTransferDelegateScopes() {
        Map<String, Object> seqRolePool = Map.of("groups", List.of(
                Map.of("rules", List.of(Map.of("type", "user", "ids", List.of(2)))),
                Map.of("rules", List.of(Map.of("type", "role", "ids", List.of(5))))
        ));
        RawData rawData = new RawData();
        rawData.setNodes(List.of(
                node("start", "startEvent", Map.of("label", "开始")),
                node("applyNode", "userTask", Map.of(
                        "label", "申请人",
                        "assigneeStrategy", "applicant_self",
                        "approvalMode", "single",
                        "actionButtons", "pass,transfer,delegate",
                        "transferScope", "candidate_pool",
                        "delegateScope", "bad_scope"
                )),
                node("seqWarn", "userTask", Map.of(
                        "label", "顺序会签含角色",
                        "assigneeStrategy", "specified",
                        "approvalMode", "sequential_countersign",
                        "candidatePool", seqRolePool,
                        "backMultiInstancePolicy", "skip_approved",
                        "actionButtons", "pass,transfer,delegate",
                        "transferScope", "specified",
                        "transferPool", userPool(3),
                        "delegateScope", "same_org"
                )),
                node("badScopes", "userTask", Map.ofEntries(
                        Map.entry("label", "异常转办委派范围"),
                        Map.entry("assigneeStrategy", "random"),
                        Map.entry("approvalMode", "sequential_countersign"),
                        Map.entry("candidatePool", userPool(2, 3)),
                        Map.entry("randomCount", 0),
                        Map.entry("actionButtons", "pass,transfer,delegate"),
                        Map.entry("transferScope", "specified"),
                        Map.entry("transferPool", rulePool("group", List.of(8))),
                        Map.entry("delegateScope", "specified"),
                        Map.entry("delegatePool", Map.of("groups", List.of()))
                )),
                node("uncheckedButtons", "userTask", Map.of(
                        "label", "未开按钮忽略脏范围",
                        "assigneeStrategy", "specified",
                        "approvalMode", "single",
                        "candidatePool", userPool(2),
                        "actionButtons", "pass",
                        "transferScope", "bad_unused",
                        "delegateScope", "bad_unused"
                )),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        rawData.setEdges(List.of(
                edge("e0", "start", "applyNode", null),
                edge("e1", "applyNode", "seqWarn", null),
                edge("e2", "seqWarn", "badScopes", null),
                edge("e3", "badScopes", "uncheckedButtons", null),
                edge("e4", "uncheckedButtons", "end", null)
        ));
        when(candidateResolver.evaluatePool(any())).thenReturn(poolEval(List.of(2)));

        ProcessValidationResultVO res = validator.validate("p_2a", "二阶段A校验", "oa", null, rawData, null).result();
        assertFalse(res.isValid());
        // applyNode 禁止转办/委派 + applicant_self 禁 candidate_pool + 非法 delegateScope
        assertTrue(hasIssue(res.getErrors(), "NODE", "applyNode", "actionButtons"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "applyNode", "transferScope"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "applyNode", "delegateScope"));
        // seqWarn 合规，仅产生顺序会签角色/部门 warning
        assertFalse(res.getErrors().stream().anyMatch(i -> "seqWarn".equals(i.getTargetId())));
        assertTrue(hasIssue(res.getWarnings(), "NODE", "seqWarn", "candidatePool"));
        // badScopes：random+sequential_countersign 缺合法 randomCount、transferPool group 禁用、delegatePool 空组
        assertTrue(hasIssue(res.getErrors(), "NODE", "badScopes", "randomCount"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "badScopes", "transferPool"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "badScopes", "delegatePool"));
        // 未勾选 transfer/delegate 时跳过范围校验
        assertFalse(res.getErrors().stream().anyMatch(i -> "uncheckedButtons".equals(i.getTargetId())));
    }

    @Test
    @DisplayName("二阶段 B：ccNode 自动抄送节点与 startEvent / applyNode / userTask 手动抄送各自强校验")
    void validateStage2BCcNodeAndManualCopyScopes() {
        RawData validRaw = new RawData();
        validRaw.setNodes(List.of(
                node("start", "startEvent", Map.of(
                        "label", "开始",
                        "allowCopy", true,
                        "copyScope", "specified",
                        "copyPool", userPool(12)
                )),
                node("applyNode", "userTask", Map.of(
                        "label", "申请人",
                        "assigneeStrategy", "applicant_self",
                        "approvalMode", "single",
                        "actionButtons", "pass,copy",
                        "copyScope", "same_org"
                )),
                node("u1", "userTask", Map.of(
                        "label", "经理审批",
                        "assigneeStrategy", "specified",
                        "approvalMode", "single",
                        "candidatePool", userPool(2),
                        "actionButtons", "pass,copy",
                        "copyScope", "candidate_pool"
                )),
                node("ccOk", "ccNode", Map.of(
                        "label", "抄送财务",
                        "ccPool", userPool(12)
                )),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        validRaw.setEdges(List.of(
                edge("e0", "start", "applyNode", null),
                edge("e1", "applyNode", "u1", null),
                edge("e2", "u1", "ccOk", null),
                edge("e3", "ccOk", "end", null)
        ));
        when(candidateResolver.evaluatePool(any())).thenReturn(poolEval(List.of(2)));

        ProcessValidationResultVO okRes = validator.validate("p_2b_ok", "抄送合规", "oa", null, validRaw, null).result();
        assertTrue(okRes.isValid(), () -> "预期无错，实际错误: " + okRes.getErrors());
        assertTrue(okRes.getWarnings().isEmpty());

        RawData badRaw = new RawData();
        badRaw.setNodes(List.of(
                node("start", "startEvent", Map.of(
                        "label", "开始",
                        "allowCopy", true,
                        "copyScope", "candidate_pool"
                )),
                node("applyNode", "userTask", Map.of(
                        "label", "申请人",
                        "assigneeStrategy", "applicant_self",
                        "approvalMode", "single",
                        "actionButtons", "pass,copy",
                        "copyScope", "candidate_pool"
                )),
                node("uSkip", "userTask", Map.of(
                        "label", "未开抄送",
                        "assigneeStrategy", "specified",
                        "approvalMode", "single",
                        "candidatePool", userPool(2),
                        "actionButtons", "pass",
                        "copyScope", "invalid_unused"
                )),
                node("ccBad", "ccNode", Map.of(
                        "ccPool", rulePool("group", List.of(7))
                )),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        badRaw.setEdges(List.of(
                edge("e0", "start", "applyNode", null),
                edge("e1", "applyNode", "uSkip", null),
                edge("e2", "uSkip", "ccBad", null),
                edge("e3", "ccBad", "end", null)
        ));

        ProcessValidationResultVO badRes = validator.validate("p_2b_bad", "抄送异常", "oa", null, badRaw, null).result();
        assertFalse(badRes.isValid());
        assertTrue(hasIssue(badRes.getErrors(), "NODE", "start", "copyScope"));
        assertTrue(hasIssue(badRes.getErrors(), "NODE", "applyNode", "copyScope"));
        assertFalse(hasIssue(badRes.getErrors(), "NODE", "applyNode", "actionButtons"));
        assertFalse(badRes.getErrors().stream().anyMatch(i -> "uSkip".equals(i.getTargetId())));
        assertTrue(hasIssue(badRes.getWarnings(), "NODE", "ccBad", "label"));
        assertTrue(hasIssue(badRes.getErrors(), "NODE", "ccBad", "ccPool"));
    }

    @Test
    @DisplayName("二阶段 C：add_sign 范围强校验、applyNode 禁配加签与 chooseMultiPolicy（single 禁 union）校验")
    void validateStage2CAddSignAndChooseMultiPolicy() {
        RawData raw = new RawData();
        raw.setNodes(List.of(
                node("start", "startEvent", Map.of("label", "开始")),
                node("applyNode", "userTask", Map.of(
                        "label", "申请人",
                        "assigneeStrategy", "applicant_self",
                        "approvalMode", "single",
                        "actionButtons", "pass,add_sign",
                        "addSignScope", "candidate_pool"
                )),
                node("uValidUnion", "userTask", Map.of(
                        "label", "多前置并集会签",
                        "assigneeStrategy", "prev_choose",
                        "approvalMode", "countersign",
                        "candidatePool", userPool(2, 3),
                        "chooseMultiPolicy", "union",
                        "actionButtons", "pass,add_sign",
                        "addSignScope", "specified",
                        "addSignPool", userPool(12)
                )),
                node("uBadSingleUnion", "userTask", Map.of(
                        "label", "单人错配并集",
                        "assigneeStrategy", "prev_choose",
                        "approvalMode", "single",
                        "candidatePool", userPool(2, 3),
                        "chooseMultiPolicy", "union",
                        "actionButtons", "pass,add_sign",
                        "addSignScope", "specified",
                        "addSignPool", rulePool("group", List.of(8))
                )),
                node("uBadPolicy", "userTask", Map.of(
                        "label", "非法聚合策略",
                        "assigneeStrategy", "prev_choose",
                        "approvalMode", "or_sign",
                        "candidatePool", userPool(2, 3),
                        "chooseMultiPolicy", "first",
                        "actionButtons", "pass"
                )),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        raw.setEdges(List.of(
                edge("e0", "start", "applyNode", null),
                edge("e1", "applyNode", "uValidUnion", null),
                edge("e2", "uValidUnion", "uBadSingleUnion", null),
                edge("e3", "uBadSingleUnion", "uBadPolicy", null),
                edge("e4", "uBadPolicy", "end", null)
        ));
        when(candidateResolver.evaluatePool(any())).thenReturn(poolEval(List.of(2, 3)));

        ProcessValidationResultVO res = validator.validate("p_2c", "二阶段C校验", "oa", null, raw, null).result();
        assertFalse(res.isValid());
        assertTrue(hasIssue(res.getErrors(), "NODE", "applyNode", "actionButtons"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "applyNode", "addSignScope"));
        assertFalse(res.getErrors().stream().anyMatch(i -> "uValidUnion".equals(i.getTargetId())));
        assertTrue(hasIssue(res.getErrors(), "NODE", "uBadSingleUnion", "chooseMultiPolicy"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "uBadSingleUnion", "addSignPool"));
        assertTrue(hasIssue(res.getErrors(), "NODE", "uBadPolicy", "chooseMultiPolicy"));
    }

    @Test
    @DisplayName("统一策略组强校验：单组交集为空给 Warning、排除后全空给 Error、拦截虚拟根 -1 与空规则组")
    void validateCandidatePoolStrategyGroupEdgeCases() {
        Map<String, Object> twoGroupsWithOneEmpty = Map.of("groups", List.of(
                Map.of("rules", List.of(Map.of("type", "dept", "ids", List.of(10), "includeSubDept", true),
                        Map.of("type", "role", "ids", List.of(99)))),
                Map.of("rules", List.of(Map.of("type", "user", "ids", List.of(2))))
        ));
        Map<String, Object> allExcludedPool = Map.of(
                "groups", List.of(Map.of("rules", List.of(Map.of("type", "user", "ids", List.of(2))))),
                "excludes", List.of(Map.of("type", "user", "ids", List.of(2)))
        );
        Map<String, Object> badRootDeptPool = Map.of("groups", List.of(
                Map.of("rules", List.of(Map.of("type", "dept", "ids", List.of(-1))))
        ));

        RawData raw = new RawData();
        raw.setNodes(List.of(
                node("start", "startEvent", Map.of("label", "开始")),
                node("uWarnOneEmpty", "userTask", Map.of(
                        "label", "单组交空警告",
                        "assigneeStrategy", "specified",
                        "approvalMode", "countersign",
                        "candidatePool", twoGroupsWithOneEmpty,
                        "actionButtons", "pass"
                )),
                node("uAllExcluded", "userTask", Map.of(
                        "label", "排除后全空",
                        "assigneeStrategy", "specified",
                        "approvalMode", "countersign",
                        "candidatePool", allExcludedPool,
                        "actionButtons", "pass"
                )),
                node("uBadRootDept", "userTask", Map.of(
                        "label", "虚拟根部门非法",
                        "assigneeStrategy", "specified",
                        "approvalMode", "countersign",
                        "candidatePool", badRootDeptPool,
                        "actionButtons", "pass"
                )),
                node("end", "endEvent", Map.of("label", "结束"))
        ));
        raw.setEdges(List.of(
                edge("e0", "start", "uWarnOneEmpty", null),
                edge("e1", "uWarnOneEmpty", "uAllExcluded", null),
                edge("e2", "uAllExcluded", "uBadRootDept", null),
                edge("e3", "uBadRootDept", "end", null)
        ));

        when(candidateResolver.evaluatePool(any())).thenAnswer(inv -> {
            CandidatePoolRule rule = inv.getArgument(0);
            if (rule.groups().size() == 2) {
                return new CandidateResolver.PoolEvaluation(List.of(2), List.of(0, 1), 0, false);
            }
            // 主体非空(1人)，但被 excludes 排空 -> rawUnionEmpty=false, userIds=[]
            return new CandidateResolver.PoolEvaluation(List.of(), List.of(1), 1, false);
        });

        ProcessValidationResultVO res = validator.validate("p_pool", "策略组边界校验", "oa", null, raw, null).result();
        assertFalse(res.isValid());
        // uWarnOneEmpty 无 Error，且产生策略组 #1 交集为空 Warning，field 固定为 candidatePool
        assertFalse(res.getErrors().stream().anyMatch(i -> "uWarnOneEmpty".equals(i.getTargetId())));
        assertTrue(res.getWarnings().stream().anyMatch(i ->
                "uWarnOneEmpty".equals(i.getTargetId())
                        && "candidatePool".equals(i.getField())
                        && i.getMessage().contains("#1")));
        // uAllExcluded 产生排除后全空 Error
        assertTrue(res.getErrors().stream().anyMatch(i ->
                "uAllExcluded".equals(i.getTargetId())
                        && "candidatePool".equals(i.getField())
                        && i.getMessage().contains("排除条件")));
        // uBadRootDept 拦截 -1 虚拟根部门
        assertTrue(hasIssue(res.getErrors(), "NODE", "uBadRootDept", "candidatePool"));
    }

    private Map<String, Object> userPool(Integer... ids) {
        return rulePool("user", List.of(ids));
    }

    private Map<String, Object> rulePool(String type, List<Integer> ids) {
        return Map.of("groups", List.of(Map.of("rules", List.of(Map.of("type", type, "ids", ids)))));
    }

    private CandidateResolver.PoolEvaluation poolEval(List<Integer> ids) {
        return new CandidateResolver.PoolEvaluation(ids, List.of(ids.size()), 0, ids.isEmpty());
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
