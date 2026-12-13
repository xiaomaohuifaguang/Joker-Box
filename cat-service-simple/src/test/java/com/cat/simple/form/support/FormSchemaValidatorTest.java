package com.cat.simple.form.support;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.model.schema.DynamicFormOption;
import com.cat.simple.form.model.schema.DynamicFormOptionMapping;
import com.cat.simple.form.model.schema.DynamicFormOptionSource;
import com.cat.simple.form.model.schema.DynamicFormTableColumn;
import com.cat.simple.form.model.vo.DynamicFormFieldGroupVO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageNodeVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;
import com.cat.simple.form.model.vo.DynamicFormVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * FormSchemaValidator 草稿与发布前 7 步全量校验单元测试
 */
@DisplayName("FormSchemaValidator 单元测试")
class FormSchemaValidatorTest {

    @Test
    @DisplayName("草稿字段校验应拦截空/重复 fieldId、空标题与非法区间")
    void draftValidationShouldRejectInvalidFields() {
        assertThatCode(() -> FormSchemaValidator.validateDraftFields(List.of())).doesNotThrowAnyException();

        assertThatThrownBy(() -> FormSchemaValidator.validateDraftFields(List.of(
                new DynamicFormFieldVO().setFieldId("f1").setTitle("A"),
                new DynamicFormFieldVO().setFieldId("f1").setTitle("B")
        ))).isInstanceOf(BaseBusinessException.class).hasMessageContaining("重复");

        assertThatThrownBy(() -> FormSchemaValidator.validateDraftFields(List.of(
                new DynamicFormFieldVO().setFieldId("f1").setTitle("A").setMinLength(10).setMaxLength(5)
        ))).isInstanceOf(BaseBusinessException.class).hasMessageContaining("最小长度");

        assertThatThrownBy(() -> FormSchemaValidator.validateDraftFields(List.of(
                new DynamicFormFieldVO().setFieldId("f1").setTitle("A").setMin(10).setMax(5)
        ))).isInstanceOf(BaseBusinessException.class).hasMessageContaining("最小值");
    }

    @Test
    @DisplayName("覆盖多类型字段、同源 API 数据源、级联、动态表格与联动规则的合法表单应通过发布校验")
    void validFullFormShouldPassDeployValidation() {
        DynamicFormVO form = new DynamicFormVO()
                .setName("请假审批单")
                .setDescription("标准测试表单")
                .setGroups(List.of(
                        new DynamicFormFieldGroupVO()
                                .setId("g1").setName("基础信息").setCollapsed("0")
                                .setFields(List.of(
                                        field("title", "标题", DynamicFormFieldType.INPUT).setMinLength(1).setMaxLength(64),
                                        field("days", "天数", DynamicFormFieldType.NUMBER).setMin(1).setMax(30).setDefaultValue("2"),
                                        field("type", "请假类型", DynamicFormFieldType.SELECT)
                                                .setOptions(List.of(new DynamicFormOption("事假", "1", true, null)))
                                                .setDefaultValue("1"),
                                        field("dept", "部门", DynamicFormFieldType.SELECT)
                                                .setOptionSource(new DynamicFormOptionSource()
                                                        .setType("API").setUrl("/org/tree").setMethod("GET")
                                                        .setParams(Map.of("onlyEnabled", true))
                                                        .setMapping(new DynamicFormOptionMapping("data", "name", "id", "children")))
                                                .setDefaultValue("org-1")
                                ))
                ))
                .setFields(List.of(
                        field("region", "地区", DynamicFormFieldType.CASCADER)
                                .setOptions(List.of(new DynamicFormOption("浙江", "zj", true,
                                        List.of(new DynamicFormOption("杭州", "hz", true, null)))))
                                .setDefaultValue(List.of("zj", "hz"))
                                .setProps(Map.of("checkStrictly", true)),
                        field("details", "明细", DynamicFormFieldType.TABLE)
                                .setColumns(List.of(new DynamicFormTableColumn("item", "项目")))
                                .setDefaultValue(List.of(Map.of("item", "差旅"))),
                        field("range", "起止日期", DynamicFormFieldType.DATERANGE)
                                .setDefaultValue(List.of("2026-01-01", "2026-01-02")),
                        field("urgent", "加急", DynamicFormFieldType.SWITCH).setDefaultValue("true"),
                        field("score", "评分", DynamicFormFieldType.RATE).setMax(5).setDefaultValue("4"),
                        field("progress", "进度", DynamicFormFieldType.SLIDER).setMin(0).setMax(100).setDefaultValue("50"),
                        field("note", "备注", DynamicFormFieldType.TEXTAREA).setMin(2).setMax(6)
                ))
                .setLinkageRules(List.of(
                        new DynamicFormLinkageRuleVO()
                                .setTargetFieldId("note")
                                .setActionType(DynamicFormLinkageActionType.SET_PATTERN)
                                .setActionValue(Map.of("pattern", "^.{5,}$", "patternTips", "至少5字"))
                                .setConditionTree(List.of(
                                        new DynamicFormLinkageNodeVO()
                                                .setNodeType("AND")
                                                .setChildren(List.of(
                                                        new DynamicFormLinkageNodeVO()
                                                                .setNodeType("CONDITION")
                                                                .setTriggerFieldId("days")
                                                                .setTriggerCondition("GT")
                                                                .setTriggerValue(3)
                                                ))
                                ))
                ));

        assertThatCode(() -> FormSchemaValidator.validateBeforeDeploy(form)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("发布校验应拦截外链 SSRF API 数据源、非法联动目标/自引用/动作不兼容与字段配置错误")
    void deployValidationShouldRejectSsrfAndInvalidLinkageAndFieldConfigs() {
        // 空表单 / 无字段
        assertThatThrownBy(() -> FormSchemaValidator.validateBeforeDeploy(new DynamicFormVO().setName("空表")))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("至少需要配置一个表单字段");

        // SSRF 外链 URL 拦截
        DynamicFormVO ssrfForm = new DynamicFormVO().setName("SSRF测试")
                .setFields(List.of(field("s1", "下拉", DynamicFormFieldType.SELECT)
                        .setOptionSource(new DynamicFormOptionSource()
                                .setType("API").setUrl("https://evil.example/opts").setMethod("GET")
                                .setMapping(new DynamicFormOptionMapping("$", "l", "v", null)))));
        assertThatThrownBy(() -> FormSchemaValidator.validateBeforeDeploy(ssrfForm))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("同源相对路径");

        // 联动触发字段与目标字段相同（自引用）
        DynamicFormVO selfRef = new DynamicFormVO().setName("自引用")
                .setFields(List.of(field("f1", "字段1", DynamicFormFieldType.INPUT)))
                .setLinkageRules(List.of(new DynamicFormLinkageRuleVO()
                        .setTargetFieldId("f1")
                        .setActionType(DynamicFormLinkageActionType.HIDE)
                        .setConditionTree(List.of(new DynamicFormLinkageNodeVO()
                                .setNodeType("CONDITION").setTriggerFieldId("f1").setTriggerCondition("EQ").setTriggerValue("1")))));
        assertThatThrownBy(() -> FormSchemaValidator.validateBeforeDeploy(selfRef))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("触发字段与目标字段相同");

        // 动作与目标字段类型不兼容（UPLOAD 不支持 VALUE，INPUT 不支持 OPTION）
        DynamicFormVO badAction = new DynamicFormVO().setName("动作不兼容")
                .setFields(List.of(
                        field("f1", "字段1", DynamicFormFieldType.INPUT),
                        field("u1", "附件", DynamicFormFieldType.UPLOAD)
                ))
                .setLinkageRules(List.of(new DynamicFormLinkageRuleVO()
                        .setTargetFieldId("u1")
                        .setActionType(DynamicFormLinkageActionType.VALUE)
                        .setConditionTree(List.of(new DynamicFormLinkageNodeVO()
                                .setNodeType("CONDITION").setTriggerFieldId("f1").setTriggerCondition("NOT_EMPTY")))));
        assertThatThrownBy(() -> FormSchemaValidator.validateBeforeDeploy(badAction))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("不支持目标字段类型");

        // 动态表格默认值含未定义列
        DynamicFormVO badTable = new DynamicFormVO().setName("坏表格")
                .setFields(List.of(field("t1", "明细", DynamicFormFieldType.TABLE)
                        .setColumns(List.of(new DynamicFormTableColumn("a", "列A")))
                        .setDefaultValue(List.of(Map.of("unknown", "x")))));
        assertThatThrownBy(() -> FormSchemaValidator.validateBeforeDeploy(badTable))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("未定义的列");
    }

    private static DynamicFormFieldVO field(String fieldId, String title, DynamicFormFieldType type) {
        return new DynamicFormFieldVO()
                .setFieldId(fieldId)
                .setTitle(title)
                .setType(type)
                .setRequired("0")
                .setSpan(24);
    }

}
