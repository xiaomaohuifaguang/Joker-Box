package com.cat.simple.form.support;

import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.model.vo.DynamicFormLinkageNodeVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LinkageEngine 树形嵌套联动规则评估引擎单元测试
 */
@DisplayName("LinkageEngine 单元测试")
class LinkageEngineTest {

    @Test
    @DisplayName("应正确评估 AND/OR 嵌套条件树及全部 11 种运算符与动作覆写")
    void shouldEvaluateNestedConditionsOperatorsAndActions() {
        DynamicFormLinkageRuleVO hideRule = rule("targetA", DynamicFormLinkageActionType.HIDE, null,
                and(
                        cond("status", "EQ", "closed"),
                        or(
                                cond("amount", "GT", 100),
                                cond("tags", "IN", List.of("vip", "urgent"))
                        )
                ));
        DynamicFormLinkageRuleVO disabledRule = rule("targetB", DynamicFormLinkageActionType.DISABLED, true,
                cond("remark", "EMPTY", null));
        DynamicFormLinkageRuleVO patternAndSpanRule = rule("targetC", DynamicFormLinkageActionType.SET_PATTERN,
                Map.of("pattern", "^[0-9]{4}$", "patternTips", "需4位数字"),
                cond("code", "REGEX", "^A.*"));
        DynamicFormLinkageRuleVO spanRule = rule("targetC", DynamicFormLinkageActionType.SET_SPAN,
                Map.of("span", 12),
                cond("score", "GE", 60));
        DynamicFormLinkageRuleVO requiredRule = rule("targetC", DynamicFormLinkageActionType.REQUIRED, true,
                cond("level", "NOT_IN", List.of("low")));
        DynamicFormLinkageRuleVO disabledOffRule = rule("targetD", DynamicFormLinkageActionType.HIDE, null,
                cond("status", "EQ", "closed")).setEnable(false);

        Map<String, Object> data = Map.of(
                "status", "closed",
                "amount", 50,
                "tags", List.of("vip"),
                "remark", "  ",
                "code", "A123",
                "score", 80,
                "level", "high"
        );

        List<DynamicFormLinkageRuleVO> rules = List.of(
                hideRule, disabledRule, patternAndSpanRule, spanRule, requiredRule, disabledOffRule
        );

        Map<String, LinkageEngine.FieldEffect> effects = LinkageEngine.evalFieldEffects(rules, data);
        assertThat(effects.get("targetA").visible()).isFalse();
        assertThat(effects.get("targetB").disabled()).isTrue();
        assertThat(effects.get("targetC").pattern()).isEqualTo("^[0-9]{4}$");
        assertThat(effects.get("targetC").patternTips()).isEqualTo("需4位数字");
        assertThat(effects.get("targetC").span()).isEqualTo(12);
        assertThat(effects.get("targetC").required()).isTrue();
        assertThat(effects).doesNotContainKey("targetD");
    }

    @Test
    @DisplayName("应覆盖 NE/LT/LE/NOT_EMPTY/数组 IN/NOT_IN/非法数字/非法正则与空输入边界")
    void shouldHandleEdgeCasesAndArrayOperators() {
        assertThat(LinkageEngine.evalFieldEffects(List.of(), Map.of())).isEmpty();
        assertThat(LinkageEngine.evalFieldEffects(List.of(rule("x", DynamicFormLinkageActionType.SHOW, null, null)), null))
                .isEmpty();

        List<DynamicFormLinkageRuleVO> rules = List.of(
                rule("f1", DynamicFormLinkageActionType.SHOW, null, cond("a", "NE", "x")),
                rule("f2", DynamicFormLinkageActionType.ENABLED, null, cond("num", "LT", 10)),
                rule("f3", DynamicFormLinkageActionType.SET_SPAN, 8, cond("num", "LE", 5)),
                rule("f4", DynamicFormLinkageActionType.HIDE, null, cond("arr", "IN", new Object[]{"k1", "k2"})),
                rule("f5", DynamicFormLinkageActionType.HIDE, null, cond("arr", "NOT_IN", new Object[]{"z1"})),
                rule("f6", DynamicFormLinkageActionType.HIDE, null, cond("nonEmpty", "NOT_EMPTY", null)),
                rule("f7", DynamicFormLinkageActionType.HIDE, null, cond("badNum", "GT", 1)),
                rule("f8", DynamicFormLinkageActionType.HIDE, null, cond("a", "REGEX", "[invalid"))
        );

        Map<String, Object> data = Map.of(
                "a", "y",
                "num", 5,
                "arr", new Object[]{"k2", "k3"},
                "nonEmpty", List.of("item"),
                "badNum", "abc"
        );

        Map<String, LinkageEngine.FieldEffect> effects = LinkageEngine.evalFieldEffects(rules, data);
        assertThat(effects).containsKeys("f1", "f2", "f3", "f4", "f5", "f6");
        assertThat(effects.get("f3").span()).isEqualTo(8);
        assertThat(effects).doesNotContainKeys("f7", "f8");
    }

    private static DynamicFormLinkageRuleVO rule(String target, DynamicFormLinkageActionType action,
                                                 Object actionValue, DynamicFormLinkageNodeVO root) {
        return new DynamicFormLinkageRuleVO()
                .setTargetFieldId(target)
                .setActionType(action)
                .setActionValue(actionValue)
                .setEnable(true)
                .setConditionTree(root == null ? List.of() : List.of(root));
    }

    private static DynamicFormLinkageNodeVO and(DynamicFormLinkageNodeVO... children) {
        return new DynamicFormLinkageNodeVO().setNodeType("AND").setChildren(List.of(children));
    }

    private static DynamicFormLinkageNodeVO or(DynamicFormLinkageNodeVO... children) {
        return new DynamicFormLinkageNodeVO().setNodeType("OR").setChildren(List.of(children));
    }

    private static DynamicFormLinkageNodeVO cond(String fieldId, String op, Object value) {
        return new DynamicFormLinkageNodeVO()
                .setNodeType("CONDITION")
                .setTriggerFieldId(fieldId)
                .setTriggerCondition(op)
                .setTriggerValue(value);
    }

}
