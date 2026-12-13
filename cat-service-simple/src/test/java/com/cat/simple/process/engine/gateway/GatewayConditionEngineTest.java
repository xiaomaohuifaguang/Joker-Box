package com.cat.simple.process.engine.gateway;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.enums.NodeFieldCategoryEnum;
import com.cat.simple.process.mapper.ProcessGatewayConditionMapper;
import com.cat.simple.process.mapper.ProcessGatewayConditionNodeMapper;
import com.cat.simple.process.model.vo.ProcessGatewayConditionNodeVO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionVO;
import com.cat.simple.process.service.ProcessFormService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("网关条件运算符、校验器与规则树求值引擎单元测试")
class GatewayConditionEngineTest {

    private final ConditionOperatorRegistry registry = new ConditionOperatorRegistry();
    private final ConditionValueResolver valueResolver = new ConditionValueResolver();
    private final GatewayConditionValidator validator = new GatewayConditionValidator(registry);

    @Mock
    private ProcessGatewayConditionMapper conditionMapper;
    @Mock
    private ProcessGatewayConditionNodeMapper nodeMapper;
    @Mock
    private ProcessFormService processFormService;

    @Test
    @DisplayName("11 种运算符全量语义校验（含 BigDecimal、多格式集合、null 互逆与异常拦截）")
    void allElevenOperatorsSemantics() {
        // EQ / NE：BigDecimal 精度、布尔忽略大小写、null 安全
        assertTrue(registry.get("EQ").compare(1, "1.00"));
        assertFalse(registry.get("NE").compare(1, "1.00"));
        assertTrue(registry.get("EQ").compare(true, "TRUE"));
        assertFalse(registry.get("EQ").compare(null, ""));
        assertTrue(registry.get("NE").compare(null, ""));

        // GT / GE / LT / LE：数值优先（"10" > "9"）、同类型 Comparable、不兼容报错
        assertTrue(registry.get("GT").compare("10", "9"));
        assertTrue(registry.get("GE").compare(10, 10.0));
        assertTrue(registry.get("LT").compare(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2)));
        assertTrue(registry.get("LE").compare(5, 5));
        assertFalse(registry.get("GT").compare(null, 5));
        assertThrows(BaseBusinessException.class, () -> registry.get("GT").compare("abc", 123));

        // IN / NOT_IN：List / 数组 / JSON 数组 / CSV，且对 null 严格互逆
        assertTrue(registry.get("IN").compare(2, List.of("1", "2.0")));
        assertTrue(registry.get("IN").compare("B", "[\"A\",\"B\"]"));
        assertTrue(registry.get("IN").compare("B", "A, B, C"));
        assertFalse(registry.get("IN").compare(null, List.of("A")));
        assertTrue(registry.get("NOT_IN").compare(null, List.of("A")));
        assertFalse(registry.get("NOT_IN").compare("A", List.of("A")));

        // EMPTY / NOT_EMPTY
        assertTrue(registry.get("EMPTY").compare(null, null));
        assertTrue(registry.get("EMPTY").compare("", null));
        assertTrue(registry.get("EMPTY").compare(List.of(), null));
        assertTrue(registry.get("NOT_EMPTY").compare("ok", null));

        // REGEX
        assertTrue(registry.get("REGEX").compare("JB-2026", "^JB-\\d{4}$"));
        assertFalse(registry.get("REGEX").compare("XX", "^JB-\\d{4}$"));
        assertThrows(BaseBusinessException.class, () -> registry.get("REGEX").compare("a", "[unclosed"));
    }

    @Test
    @DisplayName("GatewayConditionValidator：正常规则通过、非法配置精确拦截（修复旧版判空写反 Bug）")
    void validatorChecks() {
        ProcessGatewayConditionVO valid = new ProcessGatewayConditionVO()
                .setSequenceFlowId("f1")
                .setSourceNodeId("gw1")
                .setTargetNodeId("u1")
                .setConditionType(ProcessConstants.CONDITION_TYPE_CUSTOM)
                .setIsDefault(false)
                .setRuleTree(List.of(new ProcessGatewayConditionNodeVO()
                        .setNodeType(ProcessConstants.RULE_NODE_AND)
                        .setChildren(List.of(
                                new ProcessGatewayConditionNodeVO()
                                        .setNodeType(ProcessConstants.RULE_NODE_CONDITION)
                                        .setCategory(NodeFieldCategoryEnum.FORM_FIELD)
                                        .setFieldKey("amount")
                                        .setOperator("GT")
                                        .setValue(100),
                                new ProcessGatewayConditionNodeVO()
                                        .setNodeType(ProcessConstants.RULE_NODE_CONDITION)
                                        .setCategory(NodeFieldCategoryEnum.PROCESS_VARIABLE)
                                        .setFieldKey("remark")
                                        .setOperator("NOT_EMPTY")
                        ))));
        assertDoesNotThrow(() -> validator.validate(List.of(valid)));

        // category 为空应报错
        ProcessGatewayConditionVO missingCategory = new ProcessGatewayConditionVO()
                .setSequenceFlowId("f2").setSourceNodeId("gw1").setTargetNodeId("u2")
                .setConditionType(ProcessConstants.CONDITION_TYPE_CUSTOM).setIsDefault(false)
                .setRuleTree(List.of(new ProcessGatewayConditionNodeVO()
                        .setNodeType(ProcessConstants.RULE_NODE_CONDITION)
                        .setFieldKey("amount").setOperator("EQ").setValue(1)));
        assertThrows(BaseBusinessException.class, () -> validator.validate(List.of(missingCategory)));

        // 同一网关两个默认分支应报错
        ProcessGatewayConditionVO d1 = new ProcessGatewayConditionVO()
                .setSequenceFlowId("d1").setSourceNodeId("gw1").setTargetNodeId("u1").setIsDefault(true);
        ProcessGatewayConditionVO d2 = new ProcessGatewayConditionVO()
                .setSequenceFlowId("d2").setSourceNodeId("gw1").setTargetNodeId("u2").setIsDefault(true);
        assertThrows(BaseBusinessException.class, () -> validator.validate(List.of(d1, d2)));
    }

    @Test
    @DisplayName("规则树嵌套 AND/OR 同时求值 FORM_FIELD 与 PROCESS_VARIABLE（缺字段不 NPE）")
    void evaluateNestedTreeWithFormAndProcessVariables() {
        GatewayConditionEngine engine = new GatewayConditionEngine(
                conditionMapper, nodeMapper, registry, valueResolver, processFormService);

        ProcessGatewayConditionNodeVO tree = new ProcessGatewayConditionNodeVO()
                .setNodeType(ProcessConstants.RULE_NODE_AND)
                .setChildren(List.of(
                        new ProcessGatewayConditionNodeVO()
                                .setNodeType(ProcessConstants.RULE_NODE_CONDITION)
                                .setCategory(NodeFieldCategoryEnum.FORM_FIELD)
                                .setFieldKey("amount")
                                .setOperator("GE")
                                .setValue(500),
                        new ProcessGatewayConditionNodeVO()
                                .setNodeType(ProcessConstants.RULE_NODE_OR)
                                .setChildren(List.of(
                                        new ProcessGatewayConditionNodeVO()
                                                .setNodeType(ProcessConstants.RULE_NODE_CONDITION)
                                                .setCategory(NodeFieldCategoryEnum.FORM_FIELD)
                                                .setFieldKey("missingField")
                                                .setOperator("EQ")
                                                .setValue("X"),
                                        new ProcessGatewayConditionNodeVO()
                                                .setNodeType(ProcessConstants.RULE_NODE_CONDITION)
                                                .setCategory(NodeFieldCategoryEnum.PROCESS_VARIABLE)
                                                .setFieldKey("urgent")
                                                .setOperator("EQ")
                                                .setValue(true)
                                ))
                ));

        ConditionValueContext ctx = new ConditionValueContext(
                Map.of("amount", 600),
                Map.of("urgent", "true"));
        assertTrue(engine.evaluateTree(List.of(tree), ctx));

        ConditionValueContext falseCtx = new ConditionValueContext(
                Map.of("amount", 600),
                Map.of("urgent", false));
        assertFalse(engine.evaluateTree(List.of(tree), falseCtx));
    }

}
