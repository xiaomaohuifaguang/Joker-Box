package com.cat.simple.form.model.vo;

import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.model.schema.DynamicFormOption;
import com.cat.simple.form.model.schema.DynamicFormOptionSource;
import com.cat.simple.form.model.schema.DynamicFormTableColumn;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 动态表单字段定义视图对象（含运行时权限与实例回填值）
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "动态表单字段视图对象")
public class DynamicFormFieldVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "字段记录 ID")
    private String id;

    @Schema(description = "前端设计字段标识")
    private String fieldId;

    @Schema(description = "所属分组 ID")
    private String groupId;

    @Schema(description = "字段标题")
    private String title;

    @Schema(description = "字段类型")
    private DynamicFormFieldType type;

    @Schema(description = "自定义字段二级类型编码（仅 type=CUSTOM 时有效）")
    private String customType;

    @Schema(description = "是否必填（1 必填 / 0 选填）")
    private String required;

    @Schema(description = "默认值")
    private Object defaultValue;

    @Schema(description = "占位提示")
    private String placeholder;

    @Schema(description = "静态候选项")
    private List<DynamicFormOption> options;

    @Schema(description = "远程选项数据源配置")
    private DynamicFormOptionSource optionSource;

    @Schema(description = "最小长度 / 最少上传数")
    private Integer minLength;

    @Schema(description = "最大长度 / 最多上传数")
    private Integer maxLength;

    @Schema(description = "最小值 / 最少选项或行数")
    private Integer min;

    @Schema(description = "最大值 / 最多选项或行数")
    private Integer max;

    @Schema(description = "正则表达式")
    private String pattern;

    @Schema(description = "正则校验提示")
    private String patternTips;

    @Schema(description = "栅格宽度（1-24）")
    private Integer span;

    @Schema(description = "排序")
    private Integer sort;

    @Schema(description = "动态表格列定义（仅 TABLE 类型）")
    private List<DynamicFormTableColumn> columns;

    @Schema(description = "组件扩展配置")
    private Object props;

    @Schema(description = "是否可见")
    private Boolean visible;

    @Schema(description = "运行时字段权限（供流程节点注入）")
    private String permission;

    @Schema(description = "运行时实例回填值")
    private Object value;

    @Schema(description = "运行时批量水合的只读展示值（不影响纯净存储值 value）")
    private Object displayValue;

    @Schema(description = "运行时纯文本摘要（供未知组件降级展示与审批摘要使用）")
    private String displaySummary;

}
