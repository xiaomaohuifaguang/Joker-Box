package com.cat.simple.form.support;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.exception.FormValidationException;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.schema.DynamicFormOption;
import com.cat.simple.form.model.schema.DynamicFormOptionSource;
import com.cat.simple.form.model.schema.DynamicFormTableColumn;
import com.cat.simple.form.model.vo.DynamicFormLinkageNodeVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * FormDataValidator 提交数据校验器单元测试
 */
@DisplayName("FormDataValidator 单元测试")
class FormDataValidatorTest {

    @Test
    @DisplayName("合法提交数据应通过全部字段类型校验，自动裁剪未知键并跳过联动隐藏字段")
    void shouldValidateAllFieldTypesTrimUnknownKeysAndSkipHiddenFields() {
        List<DynamicFormFieldDO> fields = List.of(
                field("name", "姓名", DynamicFormFieldType.INPUT, "1").setMinLength(2).setMaxLength(10),
                field("age", "年龄", DynamicFormFieldType.NUMBER, "1").setMin(1).setMax(120),
                field("status", "状态", DynamicFormFieldType.SELECT, "1")
                        .setOptions(List.of(new DynamicFormOption("开启", "open", true, null))),
                field("tags", "标签", DynamicFormFieldType.MULTISELECT, "1").setMin(1).setMax(2)
                        .setOptions(List.of(new DynamicFormOption("A", "a", true, null))),
                field("region", "地区", DynamicFormFieldType.CASCADER, "1")
                        .setOptions(List.of(new DynamicFormOption("浙江", "zj", true,
                                List.of(new DynamicFormOption("杭州", "hz", true, null))))),
                field("multiRegion", "多地区", DynamicFormFieldType.MULTICASCADER, "0")
                        .setOptions(List.of(new DynamicFormOption("浙江", "zj", true,
                                List.of(new DynamicFormOption("杭州", "hz", true, null))))),
                field("dates", "区间", DynamicFormFieldType.DATERANGE, "1"),
                field("items", "明细", DynamicFormFieldType.TABLE, "1").setMin(1).setMax(5)
                        .setColumns(List.of(new DynamicFormTableColumn("k1", "列1"))),
                field("files", "附件", DynamicFormFieldType.UPLOAD, "1").setMinLength(1).setMaxLength(3),
                field("flag", "开关", DynamicFormFieldType.SWITCH, "0"),
                field("rate", "评分", DynamicFormFieldType.RATE, "0").setMax(5),
                field("slider", "滑块", DynamicFormFieldType.SLIDER, "0").setMin(0).setMax(100),
                field("color", "颜色", DynamicFormFieldType.COLOR, "0"),
                field("apiSel", "远程下拉", DynamicFormFieldType.SELECT, "0")
                        .setOptionSource(new DynamicFormOptionSource().setType("API")),
                field("hiddenField", "隐藏必填项", DynamicFormFieldType.INPUT, "1")
        );

        DynamicFormLinkageRuleVO hideRule = new DynamicFormLinkageRuleVO()
                .setTargetFieldId("hiddenField")
                .setActionType(DynamicFormLinkageActionType.HIDE)
                .setEnable(true)
                .setConditionTree(List.of(new DynamicFormLinkageNodeVO()
                        .setNodeType("CONDITION").setTriggerFieldId("status").setTriggerCondition("EQ").setTriggerValue("open")));

        Map<String, Object> data = new HashMap<>();
        data.put("name", "张三");
        data.put("age", 28);
        data.put("status", "open");
        data.put("tags", List.of("a"));
        data.put("region", List.of("zj", "hz"));
        data.put("multiRegion", List.of(List.of("zj", "hz")));
        data.put("dates", List.of("2026-01-01", "2026-01-05"));
        data.put("items", List.of(Map.of("k1", "v1")));
        data.put("files", List.of("file-1"));
        data.put("flag", "true");
        data.put("rate", "4.5");
        data.put("slider", "80");
        data.put("color", "#FF00AA");
        data.put("apiSel", "remote-id");
        data.put("unknownExtra", "shouldBeTrimmed");

        assertThatCode(() -> FormDataValidator.validate(fields, data, List.of(hideRule)))
                .doesNotThrowAnyException();
        assertThat(data).doesNotContainKey("unknownExtra");
    }

    @Test
    @DisplayName("各类非法值与联动覆写必填/正则时应抛出明确业务异常")
    void shouldRejectInvalidValuesAndHonorLinkageOverrides() {
        DynamicFormFieldDO phone = field("phone", "手机", DynamicFormFieldType.INPUT, "0");
        DynamicFormLinkageRuleVO reqRule = new DynamicFormLinkageRuleVO()
                .setTargetFieldId("phone")
                .setActionType(DynamicFormLinkageActionType.REQUIRED)
                .setActionValue(true)
                .setEnable(true)
                .setConditionTree(List.of(new DynamicFormLinkageNodeVO()
                        .setNodeType("CONDITION").setTriggerFieldId("needPhone").setTriggerCondition("EQ").setTriggerValue("1")));
        DynamicFormLinkageRuleVO patRule = new DynamicFormLinkageRuleVO()
                .setTargetFieldId("phone")
                .setActionType(DynamicFormLinkageActionType.SET_PATTERN)
                .setActionValue(Map.of("pattern", "^1\\d{10}$", "patternTips", "手机号格式错误"))
                .setEnable(true)
                .setConditionTree(List.of(new DynamicFormLinkageNodeVO()
                        .setNodeType("CONDITION").setTriggerFieldId("needPhone").setTriggerCondition("EQ").setTriggerValue("1")));

        List<DynamicFormFieldDO> fields = List.of(
                field("needPhone", "需要手机", DynamicFormFieldType.INPUT, "0"),
                phone
        );
        assertThatThrownBy(() -> FormDataValidator.validate(fields, new HashMap<>(Map.of("needPhone", "1")), List.of(reqRule)))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("手机 必填");
        assertThatThrownBy(() -> FormDataValidator.validate(fields,
                new HashMap<>(Map.of("needPhone", "1", "phone", "bad")), List.of(patRule)))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("手机号格式错误");

        // 颜色 / 开关 / 评分 / 表格未定义列 / 日期区间长度
        assertThatThrownBy(() -> FormDataValidator.validate(
                List.of(field("c", "颜色", DynamicFormFieldType.COLOR, "0")),
                new HashMap<>(Map.of("c", "red")), List.of()))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("#RRGGBB");

        assertThatThrownBy(() -> FormDataValidator.validate(
                List.of(field("d", "日期区间", DynamicFormFieldType.DATERANGE, "0")),
                new HashMap<>(Map.of("d", List.of("2026-01-01"))), List.of()))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("开始和结束两个日期");

        assertThatThrownBy(() -> FormDataValidator.validate(
                List.of(field("t", "明细", DynamicFormFieldType.TABLE, "0")
                        .setColumns(List.of(new DynamicFormTableColumn("a", "列A")))),
                new HashMap<>(Map.of("t", List.of(Map.of("b", 1)))), List.of()))
                .isInstanceOf(BaseBusinessException.class).hasMessageContaining("未定义的列");
    }

    @Test
    @DisplayName("日期/时间/区间（含 withTime）严格日历与起止顺序、NaN/Infinity 数值拦截与 UPLOAD 单多文件校验")
    void shouldEnforceStrictDateTimeNumberAndUploadFormats() {
        // 1. DATE / DATETIME / TIME / DATERANGE 合法值应全部通过（含 withTime 与起止相等）
        List<DynamicFormFieldDO> validFields = List.of(
                field("d1", "日期", DynamicFormFieldType.DATE, "1"),
                field("dt1", "日期时间1", DynamicFormFieldType.DATETIME, "1"),
                field("dt2", "日期时间2", DynamicFormFieldType.DATETIME, "1"),
                field("t1", "时间", DynamicFormFieldType.TIME, "1"),
                field("r1", "纯日期区间", DynamicFormFieldType.DATERANGE, "1"),
                field("r2", "含时间区间", DynamicFormFieldType.DATERANGE, "1").setProps(Map.of("withTime", true)),
                field("uSingle", "单附件", DynamicFormFieldType.UPLOAD, "1").setMax(1),
                field("uMulti", "多附件", DynamicFormFieldType.UPLOAD, "1").setMax(2)
        );
        Map<String, Object> okData = new HashMap<>();
        okData.put("d1", "2026-12-21");
        okData.put("dt1", "2026-12-21 10:30");
        okData.put("dt2", "2026-12-21T10:30:59");
        okData.put("t1", "09:15");
        okData.put("r1", List.of("2026-12-21", "2026-12-21"));
        okData.put("r2", List.of("2026-12-21 09:00", "2026-12-21 18:30"));
        okData.put("uSingle", Map.of("id", "file-100", "filename", "contract.pdf"));
        okData.put("uMulti", List.of(
                Map.of("id", "file-101", "filename", "a.png"),
                Map.of("id", "file-102", "filename", "b.png")
        ));
        assertThatCode(() -> FormDataValidator.validate(validFields, okData, List.of()))
                .doesNotThrowAnyException();

        // 2. 多字段同时出错：一次性按顺序全量收集 fieldErrors
        List<DynamicFormFieldDO> errorFields = List.of(
                field("badDate", "申请日期", DynamicFormFieldType.DATE, "1"),
                field("badDateTime", "会议时间", DynamicFormFieldType.DATETIME, "1"),
                field("badTime", "提醒时间", DynamicFormFieldType.TIME, "1"),
                field("badRange", "请假区间", DynamicFormFieldType.DATERANGE, "1"),
                field("badRangeTime", "出差区间", DynamicFormFieldType.DATERANGE, "1").setProps(Map.of("withTime", true)),
                field("badNum", "金额", DynamicFormFieldType.NUMBER, "1").setMin(0).setMax(100),
                field("badRate", "评分", DynamicFormFieldType.RATE, "1").setMax(5),
                field("badUploadId", "单附件", DynamicFormFieldType.UPLOAD, "1").setMax(1),
                field("badUploadCount", "多附件", DynamicFormFieldType.UPLOAD, "1").setMax(1)
        );
        Map<String, Object> badData = new HashMap<>();
        badData.put("badDate", "2026-02-30");
        badData.put("badDateTime", "2026-02-30 12:00");
        badData.put("badTime", "25:00");
        badData.put("badRange", List.of("2026-12-25", "2026-12-20"));
        badData.put("badRangeTime", List.of("2026-12-21 18:00", "2026-12-21 09:00"));
        badData.put("badNum", "NaN");
        badData.put("badRate", "Infinity");
        badData.put("badUploadId", Map.of("filename", "no-id.pdf"));
        badData.put("badUploadCount", List.of(Map.of("id", "f1"), Map.of("id", "f2")));

        assertThatThrownBy(() -> FormDataValidator.validate(errorFields, badData, List.of()))
                .isInstanceOf(FormValidationException.class)
                .satisfies(ex -> {
                    FormValidationException fve = (FormValidationException) ex;
                    assertThat(fve.getCode()).isEqualTo(400L);
                    assertThat(fve.getMessage()).contains("共 9 处校验未通过");
                    assertThat(fve.getFieldErrors().keySet()).containsExactly(
                            "badDate", "badDateTime", "badTime", "badRange", "badRangeTime",
                            "badNum", "badRate", "badUploadId", "badUploadCount"
                    );
                    assertThat(fve.getFieldErrors().get("badDate")).contains("yyyy-MM-dd");
                    assertThat(fve.getFieldErrors().get("badRange")).contains("结束日期不能早于开始日期");
                    assertThat(fve.getFieldErrors().get("badRangeTime")).contains("结束日期时间不能早于开始日期时间");
                    assertThat(fve.getFieldErrors().get("badNum")).contains("必须为数字");
                    assertThat(fve.getFieldErrors().get("badRate")).contains("必须是数字");
                    assertThat(fve.getFieldErrors().get("badUploadId")).contains("id");
                    assertThat(fve.getFieldErrors().get("badUploadCount")).contains("最多上传 1 个文件");
                });
    }

    private static DynamicFormFieldDO field(String fieldId, String title, DynamicFormFieldType type, String required) {
        return new DynamicFormFieldDO()
                .setFieldId(fieldId)
                .setTitle(title)
                .setType(type)
                .setRequired(required);
    }

}
