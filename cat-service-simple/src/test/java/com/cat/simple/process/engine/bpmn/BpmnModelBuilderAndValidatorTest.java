package com.cat.simple.process.engine.bpmn;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.enums.ExtensionElementEnum;
import com.cat.simple.process.enums.TaskAssigneeScopeEnum;
import com.cat.simple.process.model.designer.DesignerEdge;
import com.cat.simple.process.model.designer.DesignerNode;
import com.cat.simple.process.model.designer.RawData;
import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.ExclusiveGateway;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.ServiceTask;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("BpmnModelBuilder 与 BpmnValidator 单元测试")
class BpmnModelBuilderAndValidatorTest {

    private final BpmnModelBuilder builder = new BpmnModelBuilder();
    private final BpmnValidator validator = new BpmnValidator();

    @Test
    @DisplayName("完整画布（含排他网关、自定义/默认条件、服务任务、字段权限）编译与直接校验通过")
    void buildAndValidateFullProcess() {
        RawData rawData = new RawData();

        DesignerNode start = node("start1", "startEvent", Map.of(
                "label", "开始",
                "inheritMainForm", true,
                "fieldPermissions", List.of(Map.of("fieldKey", "amount", "permission", "REQUIRED"))
        ));
        DesignerNode gw = node("gw1", "exclusiveGateway", Map.of("label", "金额判断"));
        DesignerNode approve = node("u1", "userTask", Map.of(
                "label", "经理审批",
                "assigneeStrategy", "specified",
                "approvalMode", "countersign",
                "candidateUsers", "2,3",
                "passRate", "0.5",
                "actionButtons", "pass,back,reject",
                "backType", "prev"
        ));
        DesignerNode svc = node("s1", "serviceTask", Map.of(
                "label", "回调服务",
                "delegateExpression", "delegateDemoService",
                "async", true
        ));
        DesignerNode end = node("end1", "endEvent", Map.of("label", "结束"));
        rawData.setNodes(List.of(start, gw, approve, svc, end));

        DesignerEdge e1 = edge("e1", "start1", "gw1", null);
        DesignerEdge e2 = edge("e2", "gw1", "u1", Map.of(
                "conditionType", "CUSTOM",
                "isDefault", false,
                "ruleTree", List.of(Map.of(
                        "nodeType", "CONDITION",
                        "category", "FORM_FIELD",
                        "fieldKey", "amount",
                        "operator", "GT",
                        "value", 100
                ))
        ));
        DesignerEdge e3 = edge("e3", "gw1", "s1", Map.of("isDefault", true));
        DesignerEdge e4 = edge("e4", "u1", "end1", null);
        DesignerEdge e5 = edge("e5", "s1", "end1", null);
        rawData.setEdges(List.of(e1, e2, e3, e4, e5));

        ProcessDefinitionFormDO globalForm = new ProcessDefinitionFormDO()
                .setFormId("form-1")
                .setFormVersion("1");

        BpmnBuildResult result = builder.build("process_demo", "报销流程", "描述", rawData, globalForm);

        assertDoesNotThrow(() -> validator.validate(result.bpmnModel()));
        assertDoesNotThrow(() -> validator.validateXml(result.xmlStr()));
        assertEquals(2, result.gatewayConditions().size());
        assertEquals(1, result.nodeFormBindings().size());
        assertEquals(1, result.nodeFieldPermissions().size());
        assertEquals(ProcessConstants.PERM_REQUIRED, result.nodeFieldPermissions().get(0).getPermission());

        ExclusiveGateway gateway = (ExclusiveGateway) result.bpmnModel().getMainProcess().getFlowElement("gw1");
        assertEquals("e3", gateway.getDefaultFlow());
        SequenceFlow customFlow = (SequenceFlow) result.bpmnModel().getMainProcess().getFlowElement("e2");
        assertTrue(customFlow.getConditionExpression().contains("gatewayConditionEvaluator.evaluate"));
        ServiceTask serviceTask = (ServiceTask) result.bpmnModel().getMainProcess().getFlowElement("s1");
        assertEquals("${delegateDemoService}", serviceTask.getImplementation());
        assertTrue(serviceTask.isAsynchronous());
    }

    @Test
    @DisplayName("存在孤立不可达节点时 BpmnValidator 抛出业务异常")
    void rejectUnreachableNode() {
        RawData rawData = new RawData();
        rawData.setNodes(List.of(
                node("start1", "startEvent", Map.of("label", "开始")),
                node("u1", "userTask", Map.of("label", "主路径")),
                node("u2", "userTask", Map.of("label", "孤立环1")),
                node("u3", "userTask", Map.of("label", "孤立环2")),
                node("end1", "endEvent", Map.of("label", "结束"))
        ));
        rawData.setEdges(List.of(
                edge("e1", "start1", "u1", null),
                edge("e2", "u1", "end1", null),
                edge("e3", "u2", "u3", null),
                edge("e4", "u3", "u2", null)
        ));

        BpmnBuildResult result = builder.build("process_orphan", "测试", null, rawData, null);
        BaseBusinessException ex = assertThrows(BaseBusinessException.class,
                () -> validator.validate(result.bpmnModel()));
        assertTrue(ex.getMessage().contains("不可达"));
    }

    @Test
    @DisplayName("缺少结束事件或连线悬空时 BpmnValidator 拦截")
    void rejectMissingEndOrDanglingEdge() {
        RawData noEnd = new RawData();
        noEnd.setNodes(List.of(node("start1", "startEvent", Map.of("label", "开始"))));
        BpmnBuildResult r1 = builder.build("p1", "测试", null, noEnd, null);
        assertThrows(BaseBusinessException.class, () -> validator.validate(r1.bpmnModel()));

        RawData dangling = new RawData();
        dangling.setNodes(List.of(
                node("start1", "startEvent", Map.of("label", "开始")),
                node("end1", "endEvent", Map.of("label", "结束"))
        ));
        dangling.setEdges(List.of(edge("e1", "start1", "missing", null)));
        BpmnBuildResult r2 = builder.build("p2", "测试", null, dangling, null);
        assertThrows(BaseBusinessException.class, () -> validator.validate(r2.bpmnModel()));
    }

    @Test
    @DisplayName("ccNode 自动抄送节点与 startEvent/userTask 手动抄送扩展属性完整编译并通过 XML 往返校验")
    void buildAndRoundTripCcNodeAndManualCopyConfig() {
        RawData rawData = new RawData();
        rawData.setNodes(List.of(
                node("start1", "startEvent", Map.of(
                        "label", "发起",
                        "allowCopy", true,
                        "copyScope", "specified",
                        "copyUsers", List.of(12, 15),
                        "copyRoles", "3"
                )),
                node("u1", "userTask", Map.of(
                        "label", "审批",
                        "assigneeStrategy", "prev_choose",
                        "approvalMode", "countersign",
                        "candidateUsers", "2,3",
                        "actionButtons", "pass,copy,add_sign",
                        "copyScope", "same_org",
                        "addSignScope", "specified",
                        "addSignUsers", List.of(30, 31),
                        "chooseMultiPolicy", "union"
                )),
                node("cc1", "ccNode", Map.of(
                        "label", "抄送财务",
                        "ccUsers", List.of(20, 21),
                        "ccRoles", List.of(5),
                        "ccDepts", "9"
                )),
                node("end1", "endEvent", Map.of("label", "结束"))
        ));
        rawData.setEdges(List.of(
                edge("e1", "start1", "u1", null),
                edge("e2", "u1", "cc1", null),
                edge("e3", "cc1", "end1", null)
        ));

        BpmnBuildResult result = builder.build("process_cc", "抄送流程", null, rawData, null);
        assertDoesNotThrow(() -> validator.validate(result.bpmnModel()));
        BpmnModel roundTripped = validator.validateXml(result.xmlStr());

        StartEvent startEvent = (StartEvent) roundTripped.getMainProcess().getFlowElement("start1");
        ApprovalContext.StartCopyConfig startCopy = ApprovalContext.StartCopyConfig.from(startEvent);
        assertTrue(startCopy.allowCopy());
        assertEquals(TaskAssigneeScopeEnum.SPECIFIED, startCopy.scopeConfig().resolvedScope());
        assertEquals(List.of("12", "15"), startCopy.scopeConfig().users());
        assertEquals(List.of("3"), startCopy.scopeConfig().roles());

        UserTask ut = (UserTask) roundTripped.getMainProcess().getFlowElement("u1");
        ApprovalContext ctx = ApprovalContext.from(ut);
        assertNotNull(ctx);
        assertTrue(ctx.actionButtons().contains(ProcessConstants.ACTION_BUTTON_COPY));
        assertTrue(ctx.actionButtons().contains(ProcessConstants.ACTION_BUTTON_ADD_SIGN));
        assertEquals(TaskAssigneeScopeEnum.SAME_ORG, ctx.copyConfig().resolvedScope());
        assertEquals(TaskAssigneeScopeEnum.SPECIFIED, ctx.addSignConfig().resolvedScope());
        assertEquals(List.of("30", "31"), ctx.addSignConfig().users());
        assertTrue(ctx.isChooseMultiUnion());
        assertEquals(List.of("before", "after", "parallel"), ctx.allowedAddSignTypes());

        ServiceTask ccTask = (ServiceTask) roundTripped.getMainProcess().getFlowElement("cc1");
        assertEquals(ProcessConstants.SERVICE_TASK_DELEGATE_EXPRESSION, ccTask.getImplementationType());
        assertEquals("${" + ProcessConstants.DELEGATE_PROCESS_CC + "}", ccTask.getImplementation());
        assertEquals(List.of("20", "21"), ApprovalContext.readExtensionCsv(ccTask, ExtensionElementEnum.CC_USERS));
        assertEquals(List.of("5"), ApprovalContext.readExtensionCsv(ccTask, ExtensionElementEnum.CC_ROLES));
        assertEquals(List.of("9"), ApprovalContext.readExtensionCsv(ccTask, ExtensionElementEnum.CC_DEPTS));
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
